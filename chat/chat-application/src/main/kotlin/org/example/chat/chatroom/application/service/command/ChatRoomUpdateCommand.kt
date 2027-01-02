package org.example.chat.chatroom.application.service.command

import org.example.chat.chatroom.application.event.payload.ChatRoomUpdatedPayload
import org.example.chat.chatroom.domain.model.ChatRoomCategory

@JvmRecord
data class ChatRoomUpdateCommand(
    val roomId: String,
    val myUserId: String,
    val title: String?,
    val description: String?,
    val category: ChatRoomCategory?,
) {

    fun toPayload(): ChatRoomUpdatedPayload = ChatRoomUpdatedPayload(title, description, category)
}
