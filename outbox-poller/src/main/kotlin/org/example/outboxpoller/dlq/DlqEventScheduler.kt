package org.example.outboxpoller.dlq

import org.example.common.outbox.application.port.`in`.OutboxRelayUseCase
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

@Component
class DlqEventScheduler(
    private val outboxRelay: OutboxRelayUseCase,
    private val dlqPollerState: DlqPollerState,
    private val dlqPollerProperties: DlqPollerProperties,
) {

    @Scheduled(fixedDelayString = "\${poller.dlq.fixed-delay-ms}")
    fun poll() {
        if (!dlqPollerState.isEnabled()) return

        outboxRelay.publishDlq(dlqPollerProperties.batchSize)
    }
}
