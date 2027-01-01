package org.example.chat.exception

import org.example.common.exception.InfrastructureException

open class ChatCacheException : InfrastructureException {

    constructor(message: String) : super(message)

    constructor(message: String, cause: Throwable?) : super(message, cause)
}
