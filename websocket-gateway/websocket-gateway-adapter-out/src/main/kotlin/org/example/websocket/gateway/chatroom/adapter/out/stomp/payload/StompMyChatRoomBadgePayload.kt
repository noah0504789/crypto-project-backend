package org.example.websocket.gateway.chatroom.adapter.out.stomp.payload

import org.example.websocket.gateway.chatroom.application.service.command.MyChatRoomBadgeCommand
import java.time.Instant

data class StompMyChatRoomBadgePayload(
    val roomId: String,
    val lastMsgContent: String?,
    val lastMsgCreatedAt: Instant?,
) {

    companion object {
        fun from(command: MyChatRoomBadgeCommand) = StompMyChatRoomBadgePayload(
            roomId = command.roomId,
            lastMsgContent = command.lastMsgContent,
            lastMsgCreatedAt = command.lastMsgCreatedAt,
        )
    }
}
