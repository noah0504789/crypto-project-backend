package org.example.websocket.gateway.chatmessage.application.service.result

@JvmRecord
data class ChatMessageSendResult(
    val success: Boolean,
    val messageId: String,
    val timestamp: Long,
)
