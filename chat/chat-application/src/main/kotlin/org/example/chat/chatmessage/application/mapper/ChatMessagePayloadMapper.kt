package org.example.chat.chatmessage.application.mapper

import org.example.chat.chatmessage.domain.model.ChatMessage
import org.example.contract.chatmessage.ChatMessagePayload

object ChatMessagePayloadMapper {

    @JvmStatic
    fun toDomain(payload: ChatMessagePayload): ChatMessage =
        ChatMessage.rehydrate(payload.id, payload.roomId, payload.writerId, payload.content, payload.createdAt)

    @JvmStatic
    fun fromDomain(message: ChatMessage): ChatMessagePayload =
        ChatMessagePayload(message.id, message.roomId, message.writerId, message.content, message.createdAtInstant())
}
