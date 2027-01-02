package org.example.chat.chatroom.application.service.command

@JvmRecord
data class ChatRoomActivityCommand(
    val roomId: String,
    val memberId: String,
    val lastMsgReadSeq: Long,
    val lastMsgCreatedAtMs: Long,
)
