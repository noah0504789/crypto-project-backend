package org.example.chat.chatmessage.application.exception

import org.example.chat.chatmessage.domain.model.ChatMessage
import org.example.chat.exception.ChatPersistenceException

class ChatMessagePersistException(val rollbackTarget: ChatMessage?, message: String, cause: Throwable?) :
    ChatPersistenceException(message, cause)
