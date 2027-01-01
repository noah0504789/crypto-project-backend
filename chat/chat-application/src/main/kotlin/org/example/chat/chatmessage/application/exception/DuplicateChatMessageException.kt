package org.example.chat.chatmessage.application.exception

import org.example.chat.exception.ChatPersistenceException

class DuplicateChatMessageException(message: String, cause: Throwable?) : ChatPersistenceException(message, cause)
