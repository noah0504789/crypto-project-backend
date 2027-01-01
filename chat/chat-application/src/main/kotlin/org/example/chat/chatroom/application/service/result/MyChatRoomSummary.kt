package org.example.chat.chatroom.application.service.result

import org.example.chat.chatroom.domain.model.ChatRoom
import org.example.chat.chatroom.domain.model.ChatRoomCategory
import java.time.Instant

data class MyChatRoomSummary(
    val id: String?,
    val hostId: String?,
    val title: String?,
    val description: String?,
    val category: ChatRoomCategory?,
    val memberCnt: Int,
    val lastMsgContent: String?,
    val lastMsgCreatedAt: Instant?,
    val unreadMsgCnt: Long,
) {

    companion object {

        fun fromRoom(chatRoom: ChatRoom, lastReadSeq: Long?): MyChatRoomSummary = MyChatRoomSummary(
            id = chatRoom.id,
            hostId = chatRoom.hostId,
            title = chatRoom.title,
            description = chatRoom.description,
            category = chatRoom.category,
            memberCnt = chatRoom.memberCount(),
            lastMsgContent = chatRoom.lastMsgContent,
            lastMsgCreatedAt = chatRoom.lastMsgCreatedAt,
            unreadMsgCnt = (chatRoom.lastMsgSeq - (lastReadSeq ?: 0L)).coerceAtLeast(0L),
        )
    }
}
