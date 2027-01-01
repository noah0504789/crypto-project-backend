package org.example.outboxpoller.dlq

import org.springframework.stereotype.Component
import java.util.concurrent.atomic.AtomicBoolean

@Component
class DlqPollerState(properties: DlqPollerProperties) {

    private val enabled = AtomicBoolean(properties.enabled)

    val isEnabled: Boolean get() = enabled.get()

    fun start() {
        enabled.set(true)
    }

    fun stop() {
        enabled.set(false)
    }
}
