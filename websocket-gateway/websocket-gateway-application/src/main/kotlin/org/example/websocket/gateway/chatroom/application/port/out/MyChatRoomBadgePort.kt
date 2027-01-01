package org.example.websocket.gateway.chatroom.application.port.out

import org.example.websocket.gateway.chatroom.application.service.command.MyChatRoomBadgeCommand

interface MyChatRoomBadgePort {

    fun send(command: MyChatRoomBadgeCommand, txId: String): Boolean
}
