package org.example.outboxpoller.dlq

import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("\${api-path.dlq-poller.base}")
class DlqPollerController(private val dlqPollerState: DlqPollerState) {

    @PutMapping("\${api-path.dlq-poller.start}")
    fun start(): String {
        dlqPollerState.start()
        return "dlq poller start"
    }

    @PutMapping("\${api-path.dlq-poller.stop}")
    fun stop(): String {
        dlqPollerState.stop()
        return "dlq poller stop"
    }
}
