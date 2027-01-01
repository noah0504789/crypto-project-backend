package org.example.chat.chatroom.application.service.command

import org.example.chat.chatroom.domain.model.ChatRoomCategory

@JvmRecord
data class ChatRoomCreateCommand(
    val hostId: String,
    val title: String,
    val description: String,
    val category: ChatRoomCategory,
)
