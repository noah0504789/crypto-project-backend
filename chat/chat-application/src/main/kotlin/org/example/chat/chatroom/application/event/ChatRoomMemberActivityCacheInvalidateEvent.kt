package org.example.chat.chatroom.application.event

import com.fasterxml.jackson.annotation.JsonCreator
import com.fasterxml.jackson.annotation.JsonProperty
import org.example.chat.chatroom.application.port.`in`.ChatRoomEventHandler
import org.example.common.enums.KafkaMessageType
import org.example.common.enums.KafkaTopic
import org.example.common.event.HandleableEvent
import org.example.common.outbox.domain.OutboxDomainType
import org.example.common.outbox.domain.event.AbstractOutboxEvent

class ChatRoomMemberActivityCacheInvalidateEvent @JsonCreator constructor(
    @JsonProperty("id") val id: String,
    @JsonProperty("memberId") val memberId: String,
) : AbstractOutboxEvent(KafkaTopic.CHAT_ROOM.topicName, id, id),
    HandleableEvent<ChatRoomEventHandler> {

    override fun handle(handler: ChatRoomEventHandler, txId: String) {
        handler.handle(this, txId)
    }

    override fun getMessageType(): String = KafkaMessageType.CHAT_ROOM_MEMBER_ACTIVITY_CACHE_INVALIDATE.value

    override fun getDomainType(): OutboxDomainType = OutboxDomainType.CHAT

    override fun toString(): String = "ChatRoomMemberActivityCacheInvalidateEvent(id=$id, memberId=$memberId)"
}
