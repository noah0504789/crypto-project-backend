package org.example.websocket.gateway.chatroom.adapter.out.stomp

import io.micrometer.core.instrument.Counter
import io.micrometer.core.instrument.Gauge
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.Timer
import jakarta.annotation.PostConstruct
import jakarta.annotation.PreDestroy
import org.example.websocket.gateway.chatroom.application.port.out.MyChatRoomBadgePort
import org.example.websocket.gateway.chatroom.application.service.command.MyChatRoomBadgeCommand
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.context.annotation.Primary
import org.springframework.stereotype.Component
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/**
 * 뱃지를 방 단위 시간창으로 합쳐 brokerChannel 태스크 수를 줄인다. 뱃지는 내용이 아니라
 * 상태라 구간의 마지막 1건만 남기고 버린다 — 성립 근거와 대가는
 * `docs/modules/WEBSOCKET_GATEWAY.md` §6, 도입 근거는 PR #263.
 */
@Primary
@Component
class CoalescingMyChatRoomBadgeAdapter(
    private val delegate: DirectStompMyChatRoomBadgeAdapter,
    private val properties: BadgeCoalesceProperties,
    @Qualifier("badgeCoalesceScheduler") private val scheduler: ScheduledExecutorService,
    registry: MeterRegistry,
) : MyChatRoomBadgePort {

    private val log = LoggerFactory.getLogger(javaClass)

    private val pending = ConcurrentHashMap<String, Pending>()

    // drainPending 의 락 안에서만 만진다. 상한을 넘으면 가장 오래 배지가 없던 방부터 잊는다.
    private val lastSentAt = object : LinkedHashMap<String, Instant>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Instant>): Boolean =
            size > MAX_TRACKED_ROOMS
    }

    private val coalesced = Counter.builder("chat.badge.coalesced")
        .description("같은 방의 앞선 뱃지를 덮어써서 전송하지 않은 건수")
        .register(registry)
    private val flushed = Counter.builder("chat.badge.flushed")
        .description("합치기 창이 닫혀 실제로 전송한 뱃지 건수")
        .register(registry)
    private val stale = Counter.builder("chat.badge.stale")
        .description("이미 보낸 뱃지보다 오래돼 버린 건수")
        .register(registry)
    private val flushDuration = Timer.builder("chat.badge.flush")
        .description("뱃지 합치기 버퍼를 한 사이클 비우는 데 걸린 시간")
        .register(registry)

    init {
        Gauge.builder("chat.badge.pending", pending) { it.size.toDouble() }
            .description("전송 대기 중인 방 수")
            .register(registry)
    }

    /**
     * 즉시 반환한다. 반환값은 "전송했다"가 아니라 "접수했다"는 뜻이다 —
     * 실제 수신자 유무는 창이 닫힌 뒤 [DirectStompMyChatRoomBadgeAdapter] 가 판정한다.
     */
    override fun send(command: MyChatRoomBadgeCommand, txId: String): Boolean {
        pending.merge(command.roomId, Pending(command, txId), ::keepLatest)
        return true
    }

    // Outbox 는 생성 시각순으로 보내지만 순서를 보장하지 않는다(발행 포기 후 복구, 인스턴스 간 시계 차이).
    // 과거 뱃지가 최신을 덮지 않도록 타임스탬프로 거른다.
    private fun keepLatest(oldValue: Pending, newValue: Pending): Pending {
        coalesced.increment()

        val oldAt = oldValue.command.lastMsgCreatedAt ?: return newValue
        val newAt = newValue.command.lastMsgCreatedAt ?: return newValue

        return if (newAt < oldAt) oldValue else newValue
    }

    @PostConstruct
    fun start() {
        val windowMs = properties.windowMs
        // fixedRate 가 아니라 fixedDelay 다. brokerChannel 이 CallerRunsPolicy 라 flush 가 창보다
        // 오래 걸릴 수 있는데, fixedRate 면 밀린 실행이 연달아 터진다.
        scheduler.scheduleWithFixedDelay(::flush, windowMs, windowMs, TimeUnit.MILLISECONDS)
        log.info("[badge] coalescing started. windowMs={}", windowMs)
    }

    // 스케줄러가 주기적으로 부르고 테스트는 직접 부른다. 여러 번 불러도 안전하다.
    fun flush() = flushDuration.record(Runnable { drainPending() })

    @Synchronized
    private fun drainPending() {
        try {
            for (roomId in pending.keys) {
                val (command, txId) = pending.remove(roomId) ?: continue
                if (isStale(command)) {
                    stale.increment()
                    continue
                }

                delegate.send(command, txId)
                flushed.increment()
                command.lastMsgCreatedAt?.let { lastSentAt[roomId] = it }
            }
        } catch (e: Exception) {
            // 여기서 예외가 새면 스케줄러가 멈추고 뱃지가 영영 안 나간다.
            log.error("[badge] coalesce flush failed", e)
        }
    }

    private fun isStale(command: MyChatRoomBadgeCommand): Boolean {
        val sentAt = lastSentAt[command.roomId] ?: return false
        val createdAt = command.lastMsgCreatedAt ?: return false

        return createdAt < sentAt
    }

    // 남은 버퍼를 한 번 비우고 내려간다. 종료 중 유실을 줄이려는 최선 노력이며 보장은 아니다.
    @PreDestroy
    fun stop() = flush()

    private data class Pending(val command: MyChatRoomBadgeCommand, val txId: String)

    private companion object {
        const val MAX_TRACKED_ROOMS = 10_000
    }
}
