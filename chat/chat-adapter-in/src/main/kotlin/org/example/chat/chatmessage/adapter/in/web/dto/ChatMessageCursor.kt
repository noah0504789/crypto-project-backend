package org.example.chat.chatmessage.adapter.`in`.web.dto

// TODO: validation check
@JvmRecord
data class ChatMessageCursor(val lastMsgId: String?, val lastCreatedAtMs: Long?) {

    fun isNull(): Boolean = lastMsgId == null && lastCreatedAtMs == null
}
