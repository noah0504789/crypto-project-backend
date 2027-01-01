package org.example.websocket.gateway.chatmessage.application.port.`in`

import org.example.websocket.gateway.chatmessage.application.service.command.ChatMessageBroadcastCommand

interface ChatMessageBroadcastUseCase {

    fun broadcast(command: ChatMessageBroadcastCommand, txId: String)
}
