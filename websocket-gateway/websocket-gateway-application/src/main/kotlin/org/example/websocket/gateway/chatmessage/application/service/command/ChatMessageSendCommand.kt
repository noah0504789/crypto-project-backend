package org.example.websocket.gateway.chatmessage.application.service.command

data class ChatMessageSendCommand(
    val clientMessageId: String,
    val roomId: String,
    val writerId: String,
    val content: String,
)
