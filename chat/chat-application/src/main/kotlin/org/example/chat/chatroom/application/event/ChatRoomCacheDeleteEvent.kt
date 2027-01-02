package org.example.chat.chatroom.application.event

import com.fasterxml.jackson.annotation.JsonCreator
import com.fasterxml.jackson.annotation.JsonProperty
import org.example.chat.chatroom.application.port.`in`.ChatRoomEventHandler
import org.example.chat.chatroom.domain.model.ChatRoomCategory
import org.example.common.enums.KafkaMessageType
import org.example.common.enums.KafkaTopic
import org.example.common.event.HandleableEvent
import org.example.common.outbox.domain.OutboxDomainType
import org.example.common.outbox.domain.event.AbstractOutboxEvent

class ChatRoomCacheDeleteEvent @JsonCreator constructor(
    @JsonProperty("id") val id: String,
    @JsonProperty("category") val category: ChatRoomCategory,
    @JsonProperty("title") val title: String?,
    @JsonProperty("memberIds") memberIds: Set<String>?,
) : AbstractOutboxEvent(KafkaTopic.CHAT_ROOM.topicName, id, id),
    HandleableEvent<ChatRoomEventHandler> {

    // 저장된 JSON 의 이름이 memberids 라 생성자가 아니라 이 필드로 읽힌다.
    val memberids: Set<String> = memberIds.orEmpty()

    override fun handle(handler: ChatRoomEventHandler, txId: String) {
        handler.handle(this, txId)
    }

    override fun getMessageType(): String = KafkaMessageType.CHAT_ROOM_CACHE_DELETE.value

    override fun getDomainType(): OutboxDomainType = OutboxDomainType.CHAT

    override fun toString(): String = "ChatRoomCacheDeleteEvent(id=$id, category=$category, title=$title, memberids=$memberids)"
}
