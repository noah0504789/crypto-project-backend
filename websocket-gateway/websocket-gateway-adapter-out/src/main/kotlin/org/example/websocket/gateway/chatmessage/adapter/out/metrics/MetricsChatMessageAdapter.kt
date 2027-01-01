package org.example.websocket.gateway.chatmessage.adapter.out.metrics

import io.micrometer.core.instrument.MeterRegistry
import org.example.websocket.gateway.chatmessage.application.exception.ChatMessageCommandFailureCode
import org.example.websocket.gateway.chatmessage.application.port.out.ChatMessageMetricsPort
import org.springframework.stereotype.Component

@Component
class MetricsChatMessageAdapter(private val meterRegistry: MeterRegistry) : ChatMessageMetricsPort {

    override fun recordSaveFailure(code: ChatMessageCommandFailureCode) = record(METHOD_SAVE, code)

    override fun recordHardDeleteFailure(code: ChatMessageCommandFailureCode) = record(METHOD_HARD_DELETE, code)

    private fun record(method: String, code: ChatMessageCommandFailureCode) {
        meterRegistry.counter(
            METRIC_NAME,
            TARGET_TAG,
            TARGET_CHAT_SERVICE,
            METHOD_TAG,
            method,
            CODE_TAG,
            code.name,
        ).increment()
    }

    private companion object {
        const val METRIC_NAME = "ws.grpc.client.errors"
        const val TARGET_TAG = "target"
        const val TARGET_CHAT_SERVICE = "chat-service"
        const val METHOD_TAG = "method"
        const val METHOD_SAVE = "save"
        const val METHOD_HARD_DELETE = "hardDelete"
        const val CODE_TAG = "code"
    }
}
