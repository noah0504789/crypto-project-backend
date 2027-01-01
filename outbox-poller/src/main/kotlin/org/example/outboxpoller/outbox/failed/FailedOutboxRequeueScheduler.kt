package org.example.outboxpoller.outbox.failed

import org.example.common.outbox.application.port.`in`.OutboxRelayUseCase
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

@Component
class FailedOutboxRequeueScheduler(
    private val outboxRelay: OutboxRelayUseCase,
    private val state: FailedOutboxPollerState,
    private val properties: FailedOutboxPollerProperties,
) {

    @Scheduled(fixedDelayString = "\${poller.outbox-failed.fixed-delay-ms}")
    fun poll() {
        if (!state.isEnabled) return

        val count = outboxRelay.requeueFailed(properties.batchSize)
        if (count > 0) {
            log.info("[outbox-failed] requeued count={}", count)
        }
    }

    private companion object {
        val log = LoggerFactory.getLogger(FailedOutboxRequeueScheduler::class.java)
    }
}
