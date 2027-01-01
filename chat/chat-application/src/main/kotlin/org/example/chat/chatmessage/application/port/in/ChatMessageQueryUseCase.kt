package org.example.chat.chatmessage.application.port.`in`

import org.example.chat.chatmessage.application.service.query.ListChatMessagesQuery
import org.example.chat.chatmessage.domain.model.ChatMessage

interface ChatMessageQueryUseCase {

    fun listMessages(query: ListChatMessagesQuery): List<ChatMessage>
}
