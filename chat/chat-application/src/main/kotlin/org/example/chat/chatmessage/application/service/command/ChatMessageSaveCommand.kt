package org.example.chat.chatmessage.application.service.command

@JvmRecord
data class ChatMessageSaveCommand(
    val messageId: String,
    val roomId: String,
    val writerId: String,
    val content: String,
    val clientMessageId: String?,
)
