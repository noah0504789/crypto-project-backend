package org.example.chat.chatmessage.adapter.`in`.web.dto

import org.example.chat.chatmessage.domain.model.ChatMessage
import java.time.Instant

data class ChatMessageResponse(
    val id: String,
    val roomId: String,
    val writerId: String,
    val content: String,
    val createdAt: Instant,
) {

    companion object {

        fun fromDomain(entity: ChatMessage): ChatMessageResponse = ChatMessageResponse(
            id = entity.id,
            roomId = entity.roomId,
            writerId = entity.writerId,
            content = entity.content,
            createdAt = entity.createdAtInstant(),
        )
    }
}
