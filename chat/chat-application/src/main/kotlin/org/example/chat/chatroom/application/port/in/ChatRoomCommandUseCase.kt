package org.example.chat.chatroom.application.port.`in`

import org.example.chat.chatroom.application.service.command.ChatRoomActivityCommand
import org.example.chat.chatroom.application.service.command.ChatRoomCreateCommand
import org.example.chat.chatroom.application.service.command.ChatRoomUpdateCommand

interface ChatRoomCommandUseCase {

    fun create(command: ChatRoomCreateCommand)

    fun update(command: ChatRoomUpdateCommand)

    fun join(roomId: String, memberId: String): Boolean

    fun leave(roomId: String, memberId: String)

    fun delete(roomId: String, myUserId: String)

    fun activity(command: ChatRoomActivityCommand)
}
