package org.example.outboxpoller.outbox.failed

import jakarta.annotation.PostConstruct
import org.springframework.stereotype.Component

@Component
class FailedOutboxPollerStateInitializer(
    private val state: FailedOutboxPollerState,
    private val properties: FailedOutboxPollerProperties,
) {

    @PostConstruct
    fun init() {
        if (properties.enabled) {
            state.start()
        } else {
            state.stop()
        }
    }
}
