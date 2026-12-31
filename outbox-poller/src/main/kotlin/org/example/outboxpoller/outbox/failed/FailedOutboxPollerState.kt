package org.example.outboxpoller.outbox.failed

import org.springframework.stereotype.Component
import java.util.concurrent.atomic.AtomicBoolean

@Component
class FailedOutboxPollerState {

    private val enabled = AtomicBoolean(false)

    fun isEnabled(): Boolean = enabled.get()

    fun start() {
        enabled.set(true)
    }

    fun stop() {
        enabled.set(false)
    }
}
