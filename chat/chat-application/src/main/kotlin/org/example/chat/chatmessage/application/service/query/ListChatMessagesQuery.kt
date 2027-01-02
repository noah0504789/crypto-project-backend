package org.example.chat.chatmessage.application.service.query

@JvmRecord
data class ListChatMessagesQuery(
    val roomId: String,
    val myUserId: String,
    val lastMsgId: String?,
    val lastCreatedAtMs: Long?,
    val limit: Int,
) {

    fun hasNoCursor(): Boolean = lastMsgId.isNullOrBlank()

    fun cursorCreatedAtMs(): Long = lastCreatedAtMs ?: 0L

    companion object {

        @JvmStatic
        fun firstPage(roomId: String, myUserId: String, limit: Int): ListChatMessagesQuery =
            ListChatMessagesQuery(roomId, myUserId, null, null, limit)

        @JvmStatic
        fun prevPage(
            roomId: String,
            myUserId: String,
            lastMsgId: String?,
            lastCreatedAtMs: Long?,
            limit: Int,
        ): ListChatMessagesQuery = ListChatMessagesQuery(roomId, myUserId, lastMsgId, lastCreatedAtMs, limit)
    }
}
