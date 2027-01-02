package org.example.chat.chatroom.application.service.query

@JvmRecord
data class ListMyChatRoomsQuery(
    val memberId: String,
    val lastMsgId: String?,
    val lastUnreadFlag: Boolean?,
    val lastMsgCreatedAt: Long?,
    val limit: Int,
) {

    fun hasNoCursor(): Boolean = lastMsgId.isNullOrBlank()

    fun cursorLastMsgCreatedAt(): Long = lastMsgCreatedAt ?: 0L

    fun cursorUnread(): Boolean = lastUnreadFlag == true

    companion object {

        @JvmStatic
        fun firstPage(memberId: String, limit: Int): ListMyChatRoomsQuery =
            ListMyChatRoomsQuery(memberId, null, null, null, limit)

        @JvmStatic
        fun nextPage(
            memberId: String,
            lastRoomId: String?,
            lastUnreadFlag: Boolean?,
            lastMsgCreatedAt: Long?,
            limit: Int,
        ): ListMyChatRoomsQuery = ListMyChatRoomsQuery(memberId, lastRoomId, lastUnreadFlag, lastMsgCreatedAt, limit)
    }
}
