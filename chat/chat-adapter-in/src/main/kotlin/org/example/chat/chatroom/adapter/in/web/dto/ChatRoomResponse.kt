package org.example.chat.chatroom.adapter.`in`.web.dto

import org.example.chat.chatroom.domain.model.ChatRoom
import org.example.chat.chatroom.domain.model.ChatRoomCategory
import java.time.Instant

@JvmRecord
data class ChatRoomResponse(
    val id: String?,
    val hostId: String?,
    val title: String?,
    val description: String?,
    val category: ChatRoomCategory?,
    val msgCnt: Long?,
    val lastMsgSeq: Long,
    val memberCnt: Int,
    val popularity: Double,
    val createdAt: Instant?,
) {

    companion object {

        @JvmStatic
        fun fromDomain(entity: ChatRoom): ChatRoomResponse = ChatRoomResponse(
            id = entity.id,
            hostId = entity.hostId,
            title = entity.title,
            description = entity.description,
            category = entity.category,
            msgCnt = entity.msgCnt,
            lastMsgSeq = entity.lastMsgSeq,
            memberCnt = entity.memberCount(),
            popularity = entity.popularity(),
            createdAt = entity.createdAtInstant(),
        )
    }
}
