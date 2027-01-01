package org.example.outboxpoller.outbox

import org.example.common.outbox.application.port.`in`.OutboxRelayUseCase
import org.example.common.outbox.domain.OutboxDispatchType
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.time.Duration

@Component
class OutboxEventScheduler(
    private val outboxRelay: OutboxRelayUseCase,
    private val outboxPollerProperties: OutboxPollerProperties,
) {

    @Scheduled(fixedDelayString = "\${poller.outbox.general.fixed-delay-ms}")
    fun pollGeneral() = poll(OutboxDispatchType.GENERAL)

    @Scheduled(fixedDelayString = "\${poller.outbox.broadcast.fixed-delay-ms}")
    fun pollBroadcast() = poll(OutboxDispatchType.BROADCAST)

    private fun poll(type: OutboxDispatchType) {
        val item = outboxPollerProperties.get(type)
        if (!item.enabled) return

        outboxRelay.publishPending(type, item.batchSize, item.maxRetryCnt, Duration.ofMillis(item.retryDelayMs))
    }
}
