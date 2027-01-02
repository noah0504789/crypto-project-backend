package org.example.chat.chatroom.application.event.payload

import org.example.chat.chatroom.domain.model.ChatRoomCategory

data class ChatRoomUpdatedPayload(
    val title: String?,
    val description: String?,
    val category: ChatRoomCategory?,
) {

    fun toUpdateMap(): Map<String, Any> = buildMap {
        title?.let { put("title", it) }
        description?.let { put("description", it) }
        category?.let { put("category", it) }
    }
}
