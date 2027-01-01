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

class ChatRoomCacheDeleteDlqEvent @JsonCreator constructor(
    @JsonProperty("id") val id: String,
    @JsonProperty("category") val category: ChatRoomCategory,
    @JsonProperty("title") val title: String?,
    @JsonProperty("memberIds") val memberIds: Set<String>,
    @JsonProperty("errorMessage") errorMessage: String?,
) : AbstractDlqEvent(id, id, KafkaTopic.CHAT_ROOM.dlqTopicName, OutboxDomainType.CHAT, errorMessage),
    RecoverableEvent<ChatRoomDlqHandler> {

    override fun getMessageType(): String = KafkaMessageType.CHAT_ROOM_CACHE_DELETE_DLQ.value

    override fun handle(handler: ChatRoomDlqHandler) {
        handler.handle(this)
    }

    override fun toString(): String = "ChatRoomCacheDeleteDlqEvent(id=$id, category=$category, title=$title, memberIds=$memberIds)"
}
