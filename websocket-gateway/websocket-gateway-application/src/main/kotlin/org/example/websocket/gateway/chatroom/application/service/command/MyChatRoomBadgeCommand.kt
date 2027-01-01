package org.example.websocket.gateway.chatroom.application.service.command

import java.time.Instant

data class MyChatRoomBadgeCommand(
    val roomId: String,
    val memberIds: Set<String>,
    val lastMsgContent: String?,
    val lastMsgCreatedAt: Instant?,
)
