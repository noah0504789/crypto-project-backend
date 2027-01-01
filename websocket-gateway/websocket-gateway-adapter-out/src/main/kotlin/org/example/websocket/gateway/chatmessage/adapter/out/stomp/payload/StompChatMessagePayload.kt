package org.example.websocket.gateway.chatmessage.adapter.out.stomp.payload

import org.example.websocket.gateway.chatmessage.application.service.command.ChatMessageBroadcastCommand

@JvmRecord
data class StompChatMessagePayload(
    val messageId: String,
    val roomId: String,
    val writerId: String,
    val content: String,
    val timestamp: Long,
    val clientMessageId: String?,
) {

    companion object {
        fun from(command: ChatMessageBroadcastCommand) = StompChatMessagePayload(
            messageId = command.messageId,
            roomId = command.roomId,
            writerId = command.writerId,
            content = command.content,
            timestamp = command.timestamp,
            clientMessageId = command.clientMessageId,
        )
    }
}
