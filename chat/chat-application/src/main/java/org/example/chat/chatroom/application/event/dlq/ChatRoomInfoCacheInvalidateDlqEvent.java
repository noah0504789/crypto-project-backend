package org.example.chat.chatroom.application.event.dlq;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;
import lombok.ToString;
import org.example.chat.chatroom.application.port.in.ChatRoomDlqHandler;
import org.example.chat.chatroom.domain.model.ChatRoomCategory;
import org.example.common.enums.KafkaMessageType;
import org.example.common.enums.KafkaTopic;
import org.example.common.event.RecoverableEvent;
import org.example.common.dlq.domain.event.AbstractDlqEvent;
import org.example.common.outbox.domain.OutboxDomainType;

import java.util.Set;

@Getter
@ToString
public class ChatRoomInfoCacheInvalidateDlqEvent extends AbstractDlqEvent implements RecoverableEvent<ChatRoomDlqHandler> {

    private final String id;
    private final Set<ChatRoomCategory> categories;

    @JsonCreator
    public ChatRoomInfoCacheInvalidateDlqEvent(
            @JsonProperty("id") String id,
            @JsonProperty("categories") Set<ChatRoomCategory> categories,
            @JsonProperty("errorMessage") String errorMessage) {
        super(id, id, KafkaTopic.CHAT_ROOM.getDlqTopicName(), OutboxDomainType.CHAT, errorMessage);
        this.id = id;
        this.categories = categories == null ? Set.of() : Set.copyOf(categories);
    }

    @Override
    public String getMessageType() {
        return KafkaMessageType.CHAT_ROOM_INFO_CACHE_INVALIDATE_DLQ.getValue();
    }

    @Override
    public void handle(ChatRoomDlqHandler handler) {
        handler.handle(this);
    }
}
