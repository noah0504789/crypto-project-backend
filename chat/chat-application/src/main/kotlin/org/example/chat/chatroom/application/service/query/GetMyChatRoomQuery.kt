package org.example.chat.chatroom.application.service.query

@JvmRecord
data class GetMyChatRoomQuery(val roomId: String, val memberId: String) {

    companion object {

        @JvmStatic
        fun of(roomId: String, memberId: String): GetMyChatRoomQuery = GetMyChatRoomQuery(roomId, memberId)
    }
}
