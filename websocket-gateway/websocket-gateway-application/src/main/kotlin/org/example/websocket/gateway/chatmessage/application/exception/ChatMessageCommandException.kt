package org.example.websocket.gateway.chatmessage.application.exception

class ChatMessageCommandException(val code: ChatMessageCommandFailureCode, cause: Throwable?) :
    RuntimeException(code.name, cause) {

    companion object {
        fun resolveCode(error: Throwable): ChatMessageCommandFailureCode =
            generateSequence(error) { it.cause }
                .filterIsInstance<ChatMessageCommandException>()
                .firstOrNull()
                ?.code
                ?: ChatMessageCommandFailureCode.UNKNOWN
    }
}
