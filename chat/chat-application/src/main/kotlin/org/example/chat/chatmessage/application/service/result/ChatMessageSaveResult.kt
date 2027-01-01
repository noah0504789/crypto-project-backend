package org.example.chat.chatmessage.application.service.result

import org.example.chat.chatmessage.domain.model.ChatMessage

@JvmRecord
data class ChatMessageSaveResult(val id: String, val ts: Long) {

    companion object {

        fun from(message: ChatMessage): ChatMessageSaveResult =
            ChatMessageSaveResult(message.id, message.createdAtEpochMillis())
    }
}
