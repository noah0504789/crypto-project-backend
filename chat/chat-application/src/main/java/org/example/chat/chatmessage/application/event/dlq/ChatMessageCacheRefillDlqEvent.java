package org.example.chat.chatmessage.application.event.dlq;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;
import lombok.ToString;
import org.example.chat.chatmessage.application.port.in.ChatMessageDlqHandler;
import org.example.common.dlq.domain.event.AbstractDlqEvent;
import org.example.common.enums.KafkaMessageType;
import org.example.common.enums.KafkaTopic;
import org.example.common.event.RecoverableEvent;
import org.example.common.outbox.domain.OutboxDomainType;
import org.example.contract.chatmessage.ChatMessagePayload;

@Getter
@ToString
public class ChatMessageCacheRefillDlqEvent extends AbstractDlqEvent implements RecoverableEvent<ChatMessageDlqHandler> {

    private final ChatMessagePayload payload;

    @JsonCreator
    public ChatMessageCacheRefillDlqEvent(
            @JsonProperty("payload") ChatMessagePayload payload,
            @JsonProperty("errorMessage") String errorMessage
    ) {
        super(
                payload.id(),
                payload.id(),
                KafkaTopic.CHAT_MESSAGE_CACHE.getDlqTopicName(),
                OutboxDomainType.CHAT,
                errorMessage
        );
        this.payload = payload;
    }

    @Override
    public String getMessageType() {
        return KafkaMessageType.CHAT_MESSAGE_CACHE_REFILL_DLQ.getValue();
    }

    @Override
    public void handle(ChatMessageDlqHandler handler) {
        handler.handle(this);
    }
}
