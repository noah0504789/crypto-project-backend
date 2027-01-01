package org.example.websocket.gateway.chatmessage.application.port.out

import org.example.websocket.gateway.chatmessage.application.service.command.ChatMessageBroadcastCommand

interface ChatMessageBroadcastPort {

    fun broadcast(command: ChatMessageBroadcastCommand, txId: String): Boolean
}
