package org.example.websocket.gateway.chatmessage.application.service.command

@JvmRecord
data class ChatMessageSaveCommand(
    val clientMessageId: String,
    val messageId: String,
    val roomId: String,
    val writerId: String,
    val content: String,
) {

    companion object {
        @JvmStatic
        fun of(command: ChatMessageSendCommand, messageId: String) = ChatMessageSaveCommand(
            clientMessageId = command.clientMessageId,
            messageId = messageId,
            roomId = command.roomId,
            writerId = command.writerId,
            content = command.content,
        )
    }
}
