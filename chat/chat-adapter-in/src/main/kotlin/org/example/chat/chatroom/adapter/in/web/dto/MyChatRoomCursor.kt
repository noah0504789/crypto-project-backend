package org.example.chat.chatroom.adapter.`in`.web.dto

// TODO: validation check
@JvmRecord
data class MyChatRoomCursor(
    val lastRoomId: String?,
    val lastUnreadFlag: Boolean?,
    val lastMsgCreatedAtMs: Long?,
) {

    fun isNull(): Boolean = lastRoomId.isNullOrBlank() || lastUnreadFlag == null || lastMsgCreatedAtMs == null
}
