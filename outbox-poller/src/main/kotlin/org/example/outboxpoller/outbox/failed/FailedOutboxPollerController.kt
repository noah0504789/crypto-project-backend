package org.example.outboxpoller.outbox.failed

import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("\${api-path.failed-outbox-poller.base}")
class FailedOutboxPollerController(private val state: FailedOutboxPollerState) {

    @PutMapping("\${api-path.failed-outbox-poller.start}")
    fun start(): String {
        state.start()
        return "failed outbox poller start"
    }

    @PutMapping("\${api-path.failed-outbox-poller.stop}")
    fun stop(): String {
        state.stop()
        return "failed outbox poller stop"
    }
}
