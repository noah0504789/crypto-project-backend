package org.example.websocket.gateway.chatmessage.application.service.command

data class ChatMessageBroadcastCommand(
    val messageId: String,
    val roomId: String,
    val writerId: String,
    val content: String,
    val timestamp: Long,
    val clientMessageId: String?,
)
