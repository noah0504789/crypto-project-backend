package org.example.websocket.gateway.chatmessage.adapter.out.stomp

import io.micrometer.core.instrument.Counter
import io.micrometer.core.instrument.DistributionSummary
import io.micrometer.core.instrument.Gauge
import io.micrometer.core.instrument.MeterRegistry
import jakarta.annotation.PostConstruct
import jakarta.annotation.PreDestroy
import org.example.websocket.gateway.chatmessage.adapter.out.stomp.payload.StompChatMessagePayload
import org.example.websocket.gateway.chatmessage.application.port.out.ChatMessageBroadcastPort
import org.example.websocket.gateway.chatmessage.application.service.command.ChatMessageBroadcastCommand
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.context.annotation.Primary
import org.springframework.stereotype.Component
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/**
 * 같은 방의 메시지를 시간창으로 묶어 brokerChannel 태스크 수를 줄인다.
 * 도입 근거는 PR #265, 유지 이유와 실측(프레임당 24~34건)은
 * `chat/load-test-results/chatmessage/websocket-gateway/README.md` §3-0.
 */
@Primary
@Component
class BatchingChatMessageBroadcastAdapter(
    private val delegate: StompChatMessageBroadcastAdapter,
    private val properties: ChatMessageBatchProperties,
    // 뱃지 scheduler 와 공유하지 않는다. 한쪽 flush 가 늘어지면 다른 쪽까지 멈춘다.
    @Qualifier("chatMessageBatchScheduler") private val scheduler: ScheduledExecutorService,
    registry: MeterRegistry,
) : ChatMessageBroadcastPort {

    private val log = LoggerFactory.getLogger(javaClass)

    private val pending = ConcurrentHashMap<String, RoomBuffer>()

    private val buffered = Counter.builder("chat.message.batch.buffered")
        .description("배칭 버퍼에 적재한 메시지 수")
        .register(registry)
    private val frames = Counter.builder("chat.message.batch.frames")
        .description("실제로 내보낸 프레임 수")
        .register(registry)
    private val overflowFlushes = Counter.builder("chat.message.batch.overflow")
        .description("방당 상한 초과로 창을 기다리지 않고 내보낸 횟수")
        .register(registry)
    private val batchSize = DistributionSummary.builder("chat.message.batch.size")
        .description("프레임 하나에 담긴 메시지 수")
        .register(registry)

    init {
        Gauge.builder("chat.message.batch.pending.rooms", pending) { it.size.toDouble() }
            .description("전송 대기 중인 방 수")
            .register(registry)
    }

    /** 반환값은 "접수했다"는 뜻이다. */
    override fun broadcast(command: ChatMessageBroadcastCommand, txId: String): Boolean {
        if (!delegate.hasLocalSubscriber(command.roomId)) {
            return false
        }

        val size = append(command.roomId, StompChatMessagePayload.from(command), txId)
        buffered.increment()

        if (size >= properties.maxBatchSize) {
            overflowFlushes.increment()
            flushRoom(command.roomId)
        }

        return true
    }

    // 적재는 compute 안에서만, 배출은 remove 로 통째로. 맵이 키를 직렬화해주므로 버퍼에 락이 없다.
    private fun append(roomId: String, payload: StompChatMessagePayload, txId: String): Int {
        var size = 0
        pending.compute(roomId) { _, buffer ->
            (buffer ?: RoomBuffer(txId)).apply {
                messages.add(payload)
                size = messages.size
            }
        }
        return size
    }

    @PostConstruct
    fun start() {
        val windowMs = properties.windowMs
        // fixedRate 로 바꾸지 않는다. 밀린 실행이 몰려 부하를 키운다.
        scheduler.scheduleWithFixedDelay(::flush, windowMs, windowMs, TimeUnit.MILLISECONDS)
        log.info("[chat-batch] started. windowMs={}, maxBatchSize={}", windowMs, properties.maxBatchSize)
    }

    fun flush() {
        try {
            for (roomId in pending.keys) {
                flushRoom(roomId)
            }
        } catch (e: Exception) {
            // 예외가 새면 스케줄러가 멈춘다.
            log.error("[chat-batch] flush failed", e)
        }
    }

    private fun flushRoom(roomId: String) {
        val buffer = pending.remove(roomId) ?: return
        val messages = buffer.messages.toList()

        delegate.broadcastBatch(roomId, messages, buffer.txId)
        frames.increment()
        batchSize.record(messages.size.toDouble())
    }

    @PreDestroy
    fun stop() = flush()

    private class RoomBuffer(val txId: String) {
        val messages = mutableListOf<StompChatMessagePayload>()
    }
}
