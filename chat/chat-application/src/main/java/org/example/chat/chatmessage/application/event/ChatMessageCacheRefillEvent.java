package org.example.chat.chatmessage.application.event;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;
import lombok.ToString;
import org.example.chat.chatmessage.application.port.in.ChatMessageCacheRefillHandler;
import org.example.common.enums.KafkaMessageType;
import org.example.common.enums.KafkaTopic;
import org.example.common.event.HandleableEvent;
import org.example.common.outbox.domain.OutboxDispatchType;
import org.example.common.outbox.domain.OutboxDomainType;
import org.example.common.outbox.domain.event.AbstractOutboxEvent;
import org.example.contract.chatmessage.ChatMessagePayload;

/** 커밋 후 캐시 저장이 실패한 메시지를 다시 채운다. 본문이 MongoDB 에 저장되기 전일 수 있어 내용을 함께 싣는다. */
@ToString
@Getter
public class ChatMessageCacheRefillEvent extends AbstractOutboxEvent implements HandleableEvent<ChatMessageCacheRefillHandler> {

    private final ChatMessagePayload payload;

    @JsonCreator
    public ChatMessageCacheRefillEvent(@JsonProperty("payload") ChatMessagePayload payload) {
        super(KafkaTopic.CHAT_MESSAGE_CACHE.getTopicName(), payload.id(), payload.roomId());
        this.payload = payload;
    }

    @Override
    public void handle(ChatMessageCacheRefillHandler handler, String txId) {
        handler.handle(this, txId);
    }

    @Override
    public String getMessageType() {
        return KafkaMessageType.CHAT_MESSAGE_CACHE_REFILL.getValue();
    }

    // 폴러의 짧은 발행 주기를 쓴다. 소비는 다른 이벤트처럼 한 인스턴스만 한다.
    @Override
    public OutboxDispatchType getDispatchType() {
        return OutboxDispatchType.BROADCAST;
    }

    @Override
    public OutboxDomainType getDomainType() {
        return OutboxDomainType.CHAT;
    }
}
