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
    fun pollGeneral() {
        val item = outboxPollerProperties.general
        if (!item.enabled) return

        outboxRelay.publishPending(OutboxDispatchType.GENERAL, item.batchSize, item.maxRetryCnt, Duration.ofMillis(item.retryDelayMs))
    }

    @Scheduled(fixedDelayString = "\${poller.outbox.broadcast.fixed-delay-ms}")
    fun pollBroadcast() {
        val item = outboxPollerProperties.broadcast
        if (!item.enabled) return

        outboxRelay.publishPending(OutboxDispatchType.BROADCAST, item.batchSize, item.maxRetryCnt, Duration.ofMillis(item.retryDelayMs))
    }
}
