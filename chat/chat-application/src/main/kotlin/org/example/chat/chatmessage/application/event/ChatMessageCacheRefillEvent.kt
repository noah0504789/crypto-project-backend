package org.example.chat.chatmessage.application.event

import com.fasterxml.jackson.annotation.JsonCreator
import com.fasterxml.jackson.annotation.JsonProperty
import org.example.chat.chatmessage.application.port.`in`.ChatMessageCacheRefillHandler
import org.example.common.enums.KafkaMessageType
import org.example.common.enums.KafkaTopic
import org.example.common.event.HandleableEvent
import org.example.common.outbox.domain.OutboxDispatchType
import org.example.common.outbox.domain.OutboxDomainType
import org.example.common.outbox.domain.event.AbstractOutboxEvent
import org.example.contract.chatmessage.ChatMessagePayload

/** 커밋 후 캐시 저장이 실패한 메시지를 다시 채운다. 본문이 MongoDB 에 저장되기 전일 수 있어 내용을 함께 싣는다. */
class ChatMessageCacheRefillEvent @JsonCreator constructor(
    @JsonProperty("payload") val payload: ChatMessagePayload,
) : AbstractOutboxEvent(KafkaTopic.CHAT_MESSAGE_CACHE.topicName, payload.id, payload.roomId),
    HandleableEvent<ChatMessageCacheRefillHandler> {

    override fun handle(handler: ChatMessageCacheRefillHandler, txId: String) {
        handler.handle(this, txId)
    }

    override fun getMessageType(): String = KafkaMessageType.CHAT_MESSAGE_CACHE_REFILL.value

    // 폴러의 짧은 발행 주기를 쓴다. 소비는 다른 이벤트처럼 한 인스턴스만 한다.
    override fun getDispatchType(): OutboxDispatchType = OutboxDispatchType.BROADCAST

    override fun getDomainType(): OutboxDomainType = OutboxDomainType.CHAT

    override fun toString(): String = "ChatMessageCacheRefillEvent(payload=$payload)"
}
