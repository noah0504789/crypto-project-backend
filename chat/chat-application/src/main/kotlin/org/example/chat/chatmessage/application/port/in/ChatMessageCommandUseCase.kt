package org.example.chat.chatmessage.application.port.`in`

import org.example.chat.chatmessage.application.service.command.ChatMessageSaveCommand
import org.example.chat.chatmessage.application.service.result.ChatMessageDeleteOutcome
import org.example.chat.chatmessage.application.service.result.ChatMessageSaveResult

interface ChatMessageCommandUseCase {

    fun save(command: ChatMessageSaveCommand): ChatMessageSaveResult

    fun hardDelete(messageId: String, roomId: String): ChatMessageDeleteOutcome
}
