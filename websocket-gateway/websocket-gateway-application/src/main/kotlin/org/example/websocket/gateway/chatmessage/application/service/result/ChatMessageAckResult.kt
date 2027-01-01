package org.example.websocket.gateway.chatmessage.application.service.result

import org.example.websocket.gateway.chatmessage.application.service.command.ChatMessageSaveCommand

@JvmRecord
data class ChatMessageAckResult(
    val messageId: String,
    val clientMessageId: String,
    val success: Boolean,
    val timestamp: Long,
) {

    companion object {
        fun from(command: ChatMessageSaveCommand, result: ChatMessageSendResult) = ChatMessageAckResult(
            messageId = result.messageId,
            clientMessageId = command.clientMessageId,
            success = result.success,
            timestamp = result.timestamp,
        )
    }
}
