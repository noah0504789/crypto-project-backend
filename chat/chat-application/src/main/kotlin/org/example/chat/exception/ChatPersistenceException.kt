package org.example.chat.exception

import org.example.common.exception.InfrastructureException

open class ChatPersistenceException(message: String, cause: Throwable?) : InfrastructureException(message, cause)
