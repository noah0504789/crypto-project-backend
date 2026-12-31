package org.example.outboxpoller.outbox.failed

import jakarta.validation.constraints.Positive
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.validation.annotation.Validated

@Validated
@ConfigurationProperties(prefix = "poller.outbox-failed")
data class FailedOutboxPollerProperties(
    val enabled: Boolean = false,
    @field:Positive val fixedDelayMs: Int,
    @field:Positive val batchSize: Int,
)
