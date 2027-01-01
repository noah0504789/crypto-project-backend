package org.example.websocket.gateway.chatroom.application.port.`in`

import org.example.websocket.gateway.chatroom.application.service.command.MyChatRoomBadgeCommand

interface MyChatRoomBadgeSendUseCase {

    fun send(command: MyChatRoomBadgeCommand, txId: String)
}
