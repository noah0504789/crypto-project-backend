package org.example.websocket.gateway.chatmessage.application.port.`in`

import org.example.websocket.gateway.chatmessage.application.service.command.ChatMessageSendCommand

interface ChatMessageSendUseCase {

    fun send(command: ChatMessageSendCommand)
}
