package org.example.websocket.gateway.adapter.`in`.websocket.config

import io.micrometer.core.instrument.Counter
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.Tags
import io.micrometer.core.instrument.binder.jvm.ExecutorServiceMetrics
import org.example.common.enums.StompDestination
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.messaging.simp.SimpMessageHeaderAccessor
import org.springframework.messaging.support.MessageHandlingRunnable
import org.springframework.scheduling.annotation.EnableAsync
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import java.util.concurrent.RejectedExecutionHandler
import java.util.concurrent.ThreadPoolExecutor

@EnableAsync
@Configuration
class ExecutorConfig {

    @Bean
    fun stompInboundExecutor(registry: MeterRegistry, properties: StompExecutorProperties): ThreadPoolTaskExecutor =
        newExecutor("stomp-in-", properties.inbound, sheddingHandler(registry, "inbound"))
            .also { it.monitor(registry, "stomp.inbound") }

    @Bean
    fun stompBrokerExecutor(registry: MeterRegistry, properties: StompExecutorProperties): ThreadPoolTaskExecutor =
        newExecutor("stomp-broker-", properties.broker, sheddingHandler(registry, "broker"))
            .also { it.monitor(registry, "stomp.broker") }

    @Bean
    fun stompOutboundExecutor(registry: MeterRegistry, properties: StompExecutorProperties): ThreadPoolTaskExecutor =
        newExecutor("stomp-out-", properties.outbound, sheddingHandler(registry, "outbound"))
            .also { it.monitor(registry, "stomp.outbound") }

    // gRPC 응답 콜백이 도는 풀. 지정하지 않으면 gRPC 기본 캐시 풀이라 스레드가 상한 없이 는다.
    // 이 풀만 버리지 않는 이유는 ADR-003 「지키는 것」.
    @Bean("chatMessageAckExecutor")
    fun chatMessageAckExecutor(registry: MeterRegistry, properties: StompExecutorProperties): ThreadPoolTaskExecutor =
        newExecutor("chat-message-ack-", properties.ack, ThreadPoolExecutor.CallerRunsPolicy())
            .also { it.monitor(registry, "chat.message.ack") }

    private fun ThreadPoolTaskExecutor.monitor(registry: MeterRegistry, name: String) {
        ExecutorServiceMetrics.monitor(registry, threadPoolExecutor, name, Tags.empty())
    }

    // AbortPolicy 를 쓰지 않는 이유는 ADR-003 「지키는 것」. 로그도 남기지 않는다 — 폭주 구간에서
    // 로깅이 다음 병목이 된다. 카운터는 기동 시 미리 만든다. 거절 때마다 빌더를 도는 것도 마찬가지다.
    private fun sheddingHandler(registry: MeterRegistry, poolName: String): RejectedExecutionHandler {
        val counters = REJECTED_KINDS.associateWith { kind ->
            Counter.builder("stomp.executor.rejected")
                .description("큐 포화로 버려진 STOMP 태스크 수")
                .tag("pool", poolName)
                .tag("kind", kind)
                .register(registry)
        }

        return RejectedExecutionHandler { task, _ -> counters.getValue(classify(task)).increment() }
    }

    // 채널 하나를 ACK·뱃지·브로드캐스트가 함께 쓴다. 무엇이 버려졌는지 갈라 보려고 목적지로 분류한다
    // (피해가 다르다 — SERVICE_FLOWS.md §15). MessageHandlingRunnable 은 원본 메시지를 꺼내는 공개 API 다.
    private fun classify(task: Runnable): String {
        val runnable = task as? MessageHandlingRunnable ?: return "unknown"
        val destination = runnable.message.headers[SimpMessageHeaderAccessor.DESTINATION_HEADER] as? String
            ?: return "none"

        return when {
            destination.startsWith(StompDestination.CHAT_ROOM_PREFIX.destination()) -> "broadcast"
            // 사용자 목적지는 브로커가 세션별로 다시 쓰므로 접미사가 붙는다. contains 로 본다.
            destination.contains(StompDestination.CHAT_ACK_QUEUE.destination()) -> "ack"
            destination.contains(StompDestination.CHAT_ROOM_BADGE_QUEUE.destination()) -> "badge"
            destination.startsWith(StompDestination.NOTIFICATION_QUEUE.destination()) -> "notification"
            else -> "other"
        }
    }

    // core == max 라 유휴 타임아웃은 스레드를 죽였다 다시 만들기만 한다(이전 측정에서 30초에 919건 생성).
    private fun newExecutor(
        threadNamePrefix: String,
        pool: StompExecutorProperties.Pool,
        rejectedExecutionHandler: RejectedExecutionHandler,
    ): ThreadPoolTaskExecutor = ThreadPoolTaskExecutor().apply {
        setThreadNamePrefix(threadNamePrefix)
        corePoolSize = pool.coreSize
        maxPoolSize = pool.maxSize
        queueCapacity = pool.queueCapacity
        setAllowCoreThreadTimeOut(false)
        setRejectedExecutionHandler(rejectedExecutionHandler)
        initialize()
    }

    private companion object {
        val REJECTED_KINDS = listOf("broadcast", "ack", "badge", "notification", "other", "none", "unknown")
    }
}
