package org.example.outboxpoller.outbox.failed

import org.springframework.stereotype.Component
import java.util.concurrent.atomic.AtomicBoolean

@Component
class FailedOutboxPollerState(properties: FailedOutboxPollerProperties) {

    private val enabled = AtomicBoolean(properties.enabled)

    val isEnabled: Boolean get() = enabled.get()

    fun start() {
        enabled.set(true)
    }

    fun stop() {
        enabled.set(false)
    }
}
