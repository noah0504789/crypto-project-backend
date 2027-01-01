package org.example.websocket.gateway.chatmessage.application.port.out

import org.example.websocket.gateway.chatmessage.application.exception.ChatMessageCommandFailureCode

interface ChatMessageMetricsPort {

    fun recordSaveFailure(code: ChatMessageCommandFailureCode)

    fun recordHardDeleteFailure(code: ChatMessageCommandFailureCode)
}
