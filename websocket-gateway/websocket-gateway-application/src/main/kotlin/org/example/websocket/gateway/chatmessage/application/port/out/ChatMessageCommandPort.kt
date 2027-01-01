package org.example.websocket.gateway.chatmessage.application.port.out

import org.example.websocket.gateway.chatmessage.application.service.command.ChatMessageHardDeleteCommand
import org.example.websocket.gateway.chatmessage.application.service.command.ChatMessageSaveCommand
import org.example.websocket.gateway.chatmessage.application.service.result.ChatMessageHardDeleteResult
import org.example.websocket.gateway.chatmessage.application.service.result.ChatMessageSendResult
import java.util.concurrent.CompletableFuture

interface ChatMessageCommandPort {

    fun save(command: ChatMessageSaveCommand): CompletableFuture<ChatMessageSendResult>

    fun hardDelete(command: ChatMessageHardDeleteCommand): CompletableFuture<ChatMessageHardDeleteResult>
}
