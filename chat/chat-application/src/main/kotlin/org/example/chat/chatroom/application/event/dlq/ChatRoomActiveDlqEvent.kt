package org.example.chat.chatroom.application.event.dlq

import com.fasterxml.jackson.annotation.JsonCreator
import com.fasterxml.jackson.annotation.JsonProperty
import org.example.chat.chatroom.application.port.`in`.ChatRoomDlqHandler
import org.example.common.dlq.domain.event.AbstractDlqEvent
import org.example.common.enums.KafkaMessageType
import org.example.common.enums.KafkaTopic
import org.example.common.event.RecoverableEvent
import org.example.common.outbox.domain.OutboxDomainType

class ChatRoomActiveDlqEvent @JsonCreator constructor(
    @JsonProperty("id") val id: String,
    @JsonProperty("memberId") val memberId: String,
    @JsonProperty("lastMsgSeq") val lastMsgSeq: Long?,
    @JsonProperty("lastMsgMs") val lastMsgMs: Long?,
    @JsonProperty("errorMessage") errorMessage: String?,
) : AbstractDlqEvent(id, id, KafkaTopic.CHAT_ROOM.dlqTopicName, OutboxDomainType.CHAT, errorMessage),
    RecoverableEvent<ChatRoomDlqHandler> {

    override fun getMessageType(): String = KafkaMessageType.CHAT_ROOM_ACTIVE_DLQ.value

    override fun handle(handler: ChatRoomDlqHandler) {
        handler.handle(this)
    }

    override fun toString(): String = "ChatRoomActiveDlqEvent(id=$id, memberId=$memberId, lastMsgSeq=$lastMsgSeq, lastMsgMs=$lastMsgMs)"
}
