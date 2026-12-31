package org.example.outboxpoller.dlq

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "poller.dlq")
data class DlqPollerProperties(
    val enabled: Boolean = false,
    val fixedDelayMs: Int,
    val batchSize: Int,
)
