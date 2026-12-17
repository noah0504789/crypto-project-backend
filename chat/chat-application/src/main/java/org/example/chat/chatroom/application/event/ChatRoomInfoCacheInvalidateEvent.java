package org.example.chat.chatroom.application.event;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;
import lombok.ToString;
import org.example.chat.chatroom.application.port.in.ChatRoomEventHandler;
import org.example.chat.chatroom.domain.model.ChatRoomCategory;
import org.example.common.enums.KafkaMessageType;
import org.example.common.enums.KafkaTopic;
import org.example.common.event.HandleableEvent;
import org.example.common.outbox.domain.OutboxDomainType;
import org.example.common.outbox.domain.event.AbstractOutboxEvent;

import java.util.Set;

/** 방 쓰기 뒤 캐시 삭제가 실패했을 때 같은 삭제를 다시 시도한다. 방 정보를 지우고 categories 의 인기방 목록에서 방을 뺀다. */
@ToString
@Getter
public class ChatRoomInfoCacheInvalidateEvent extends AbstractOutboxEvent implements HandleableEvent<ChatRoomEventHandler> {

    private final String id;
    private final Set<ChatRoomCategory> categories;

    @JsonCreator
    public ChatRoomInfoCacheInvalidateEvent(
            @JsonProperty("id") String id,
            @JsonProperty("categories") Set<ChatRoomCategory> categories) {
        super(KafkaTopic.CHAT_ROOM.getTopicName(), id, id);
        this.id = id;
        this.categories = categories == null ? Set.of() : Set.copyOf(categories);
    }

    @Override
    public void handle(ChatRoomEventHandler handler, String txId) {
        handler.handle(this, txId);
    }

    @Override
    public String getMessageType() {
        return KafkaMessageType.CHAT_ROOM_INFO_CACHE_INVALIDATE.getValue();
    }

    @Override
    public OutboxDomainType getDomainType() {
        return OutboxDomainType.CHAT;
    }
}
