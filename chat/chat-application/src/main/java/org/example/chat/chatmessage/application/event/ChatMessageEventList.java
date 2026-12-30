package org.example.chat.chatmessage.application.event;

import org.example.common.enums.KafkaMessageType;
import org.example.common.enums.KafkaTopic;
import org.example.common.outbox.domain.OutboxDispatchType;
import org.example.common.outbox.domain.OutboxDomainType;
import org.example.common.outbox.domain.event.OutboxEnvelope;
import org.example.contract.chatmessage.ChatMessageBroadcastEvent;
import org.example.contract.chatmessage.ChatMessagePayload;
import org.example.contract.chatroom.MyChatRoomBadgeBroadcastEvent;
import org.example.contract.chatroom.MyChatRoomBadgePayload;
import org.example.common.outbox.domain.event.AbstractOutboxEventList;

public class ChatMessageEventList extends AbstractOutboxEventList {

    private ChatMessageEventList() {
        super();
    }

    public static ChatMessageEventList forCacheRefill(ChatMessagePayload message) {
        return AbstractOutboxEventList.of(ChatMessageEventList::new, new ChatMessageCacheRefillEvent(message));
    }

    public static ChatMessageEventList forSavedMessage(
            ChatMessagePayload message,
            MyChatRoomBadgePayload badge,
            String clientMessageId
    ) {
        return AbstractOutboxEventList.of(
                ChatMessageEventList::new,
                new OutboxEnvelope<>(new ChatMessagePersistEvent(message),
                        KafkaMessageType.CHAT_MESSAGE_PERSIST.getValue(), KafkaTopic.CHAT_MESSAGE.getTopicName(),
                        message.id(), message.roomId(), OutboxDispatchType.GENERAL, OutboxDomainType.CHAT),
                new OutboxEnvelope<>(new ChatMessageBroadcastEvent(message, clientMessageId),
                        KafkaMessageType.CHAT_MESSAGE_BROADCAST.getValue(), KafkaTopic.CHAT_MESSAGE_BROADCAST.getTopicName(),
                        message.id(), message.roomId(), OutboxDispatchType.BROADCAST, OutboxDomainType.CHAT),
                new OutboxEnvelope<>(new MyChatRoomBadgeBroadcastEvent(badge),
                        KafkaMessageType.CHAT_ROOM_BADGE_BROADCAST.getValue(), KafkaTopic.CHAT_ROOM_BROADCAST.getTopicName(),
                        badge.id(), badge.id(), OutboxDispatchType.BROADCAST, OutboxDomainType.CHAT)
        );
    }
}
