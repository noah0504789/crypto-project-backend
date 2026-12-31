package org.example.outboxpoller.dlq

import jakarta.annotation.PostConstruct
import org.springframework.stereotype.Component

@Component
class DlqPollerStateInitializer(
    private val dlqPollerState: DlqPollerState,
    private val dlqPollerProperties: DlqPollerProperties,
) {

    @PostConstruct
    fun init() {
        if (dlqPollerProperties.enabled) {
            dlqPollerState.start()
        } else {
            dlqPollerState.stop()
        }
    }
}
