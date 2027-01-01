package org.example.chat.chatroom.application.event.dlq

import com.fasterxml.jackson.annotation.JsonCreator
import com.fasterxml.jackson.annotation.JsonProperty
import org.example.chat.chatroom.application.port.`in`.ChatRoomDlqHandler
import org.example.chat.chatroom.domain.model.ChatRoomCategory
import org.example.common.dlq.domain.event.AbstractDlqEvent
import org.example.common.enums.KafkaMessageType
import org.example.common.enums.KafkaTopic
import org.example.common.event.RecoverableEvent
import org.example.common.outbox.domain.OutboxDomainType

class ChatRoomInfoCacheInvalidateDlqEvent @JsonCreator constructor(
    @JsonProperty("id") val id: String,
    @JsonProperty("categories") categories: Set<ChatRoomCategory>?,
    @JsonProperty("errorMessage") errorMessage: String?,
) : AbstractDlqEvent(id, id, KafkaTopic.CHAT_ROOM.dlqTopicName, OutboxDomainType.CHAT, errorMessage),
    RecoverableEvent<ChatRoomDlqHandler> {

    val categories: Set<ChatRoomCategory> = categories.orEmpty().toSet()

    override fun getMessageType(): String = KafkaMessageType.CHAT_ROOM_INFO_CACHE_INVALIDATE_DLQ.value

    override fun handle(handler: ChatRoomDlqHandler) {
        handler.handle(this)
    }

    override fun toString(): String = "ChatRoomInfoCacheInvalidateDlqEvent(id=$id, categories=$categories)"
}
