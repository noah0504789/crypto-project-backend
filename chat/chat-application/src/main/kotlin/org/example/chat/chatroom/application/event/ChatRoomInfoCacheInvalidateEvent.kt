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

/** 방 쓰기 뒤 캐시 삭제가 실패했을 때 같은 삭제를 다시 시도한다. 방 정보를 지우고 categories 의 인기방 목록에서 방을 뺀다. */
class ChatRoomInfoCacheInvalidateEvent @JsonCreator constructor(
    @JsonProperty("id") val id: String,
    @JsonProperty("categories") categories: Set<ChatRoomCategory>?,
) : AbstractOutboxEvent(KafkaTopic.CHAT_ROOM.topicName, id, id),
    HandleableEvent<ChatRoomEventHandler> {

    val categories: Set<ChatRoomCategory> = categories.orEmpty().toSet()

    override fun handle(handler: ChatRoomEventHandler, txId: String) {
        handler.handle(this, txId)
    }

    override fun getMessageType(): String = KafkaMessageType.CHAT_ROOM_INFO_CACHE_INVALIDATE.value

    override fun getDomainType(): OutboxDomainType = OutboxDomainType.CHAT

    override fun toString(): String = "ChatRoomInfoCacheInvalidateEvent(id=$id, categories=$categories)"
}
