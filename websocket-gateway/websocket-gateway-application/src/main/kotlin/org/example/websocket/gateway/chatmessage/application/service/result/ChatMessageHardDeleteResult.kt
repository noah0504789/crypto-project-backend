package org.example.websocket.gateway.chatmessage.application.service.result

@JvmRecord
data class ChatMessageHardDeleteResult(
    val success: Boolean,
    val messageId: String,
    val deleted: Boolean,
    val alreadyDeleted: Boolean,
    val notFound: Boolean,
)
