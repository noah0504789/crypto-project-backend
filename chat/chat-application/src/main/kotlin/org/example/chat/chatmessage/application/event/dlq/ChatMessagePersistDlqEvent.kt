package org.example.chat.chatmessage.application.event.dlq

import com.fasterxml.jackson.annotation.JsonCreator
import com.fasterxml.jackson.annotation.JsonProperty
import org.example.chat.chatmessage.application.port.`in`.ChatMessageDlqHandler
import org.example.common.dlq.domain.event.AbstractDlqEvent
import org.example.common.enums.KafkaMessageType
import org.example.common.enums.KafkaTopic
import org.example.common.event.RecoverableEvent
import org.example.common.outbox.domain.OutboxDomainType
import org.example.contract.chatmessage.ChatMessagePayload

class ChatMessagePersistDlqEvent @JsonCreator constructor(
    @JsonProperty("payload") val payload: ChatMessagePayload,
    @JsonProperty("errorMessage") errorMessage: String?,
) : AbstractDlqEvent(payload.id, payload.id, KafkaTopic.CHAT_MESSAGE.dlqTopicName, OutboxDomainType.CHAT, errorMessage),
    RecoverableEvent<ChatMessageDlqHandler> {

    override fun getMessageType(): String = KafkaMessageType.CHAT_MESSAGE_PERSIST_DLQ.value

    override fun handle(handler: ChatMessageDlqHandler) {
        handler.handle(this)
    }

    override fun toString(): String = "ChatMessagePersistDlqEvent(payload=$payload)"
}
