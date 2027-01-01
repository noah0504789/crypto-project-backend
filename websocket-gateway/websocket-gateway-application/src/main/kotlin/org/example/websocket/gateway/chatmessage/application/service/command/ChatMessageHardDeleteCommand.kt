package org.example.websocket.gateway.chatmessage.application.service.command

@JvmRecord
data class ChatMessageHardDeleteCommand(
    val messageId: String,
    val roomId: String,
    val reason: String,
) {

    companion object {
        private const val SAVE_TIMEOUT_REASON = "save failed after timeout"

        fun dueToSaveTimeout(command: ChatMessageSaveCommand) = ChatMessageHardDeleteCommand(
            messageId = command.messageId,
            roomId = command.roomId,
            reason = SAVE_TIMEOUT_REASON,
        )
    }
}
