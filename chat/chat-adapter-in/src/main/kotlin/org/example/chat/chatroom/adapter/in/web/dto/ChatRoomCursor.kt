package org.example.chat.chatroom.adapter.`in`.web.dto

// TODO: validation check
@JvmRecord
data class ChatRoomCursor(val lastRoomId: String?, val lastPopularity: Long?) {

    fun isNull(): Boolean = lastRoomId == null && lastPopularity == null
}
