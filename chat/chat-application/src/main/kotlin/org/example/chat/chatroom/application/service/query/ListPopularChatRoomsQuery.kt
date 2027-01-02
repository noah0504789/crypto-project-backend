package org.example.chat.chatroom.application.service.query

import org.example.chat.chatroom.domain.model.ChatRoomCategory

@JvmRecord
data class ListPopularChatRoomsQuery(
    val category: ChatRoomCategory,
    val lastRoomId: String?,
    val lastPopularity: Long?,
    val limit: Int,
) {

    fun hasNoCursor(): Boolean = lastRoomId.isNullOrBlank()

    companion object {

        @JvmStatic
        fun firstPage(category: ChatRoomCategory, limit: Int): ListPopularChatRoomsQuery =
            ListPopularChatRoomsQuery(category, null, null, limit)

        @JvmStatic
        fun nextPage(
            category: ChatRoomCategory,
            lastRoomId: String?,
            lastPopularity: Long?,
            limit: Int,
        ): ListPopularChatRoomsQuery = ListPopularChatRoomsQuery(category, lastRoomId, lastPopularity, limit)
    }
}
