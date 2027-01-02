package org.example.chat.chatroom.application.port.`in`

import org.example.chat.chatroom.application.service.query.GetMyChatRoomQuery
import org.example.chat.chatroom.application.service.query.ListMyChatRoomsQuery
import org.example.chat.chatroom.application.service.query.ListPopularChatRoomsQuery
import org.example.chat.chatroom.application.service.result.MyChatRoomSummary
import org.example.chat.chatroom.domain.model.ChatRoom

interface ChatRoomQueryUseCase {

    fun getRoom(roomId: String): ChatRoom

    fun getMyRoom(query: GetMyChatRoomQuery): MyChatRoomSummary

    fun listPopularRooms(query: ListPopularChatRoomsQuery): List<ChatRoom>

    fun listMyRooms(query: ListMyChatRoomsQuery): List<MyChatRoomSummary>

    fun existsByTitle(title: String): Boolean
}
