package org.example.chat.chatroom.adapter.`in`.web.dto

import org.example.chat.chatroom.application.service.result.MyChatRoomSummary
import org.example.chat.chatroom.domain.model.ChatRoomCategory
import java.time.Instant

data class MyChatRoomResponse(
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

        fun from(summary: MyChatRoomSummary): MyChatRoomResponse = MyChatRoomResponse(
            id = summary.id,
            hostId = summary.hostId,
            title = summary.title,
            description = summary.description,
            category = summary.category,
            memberCnt = summary.memberCnt,
            lastMsgContent = summary.lastMsgContent,
            lastMsgCreatedAt = summary.lastMsgCreatedAt,
            unreadMsgCnt = summary.unreadMsgCnt,
        )
    }
}
