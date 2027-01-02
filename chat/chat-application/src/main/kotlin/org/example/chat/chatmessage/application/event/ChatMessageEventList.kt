package org.example.chat.chatmessage.application.event

import org.example.common.enums.KafkaMessageType
import org.example.common.enums.KafkaTopic
import org.example.common.outbox.domain.OutboxDispatchType
import org.example.common.outbox.domain.OutboxDomainType
import org.example.common.outbox.domain.event.AbstractOutboxEventList
import org.example.common.outbox.domain.event.OutboxEnvelope
import org.example.contract.chatmessage.ChatMessageBroadcastEvent
import org.example.contract.chatmessage.ChatMessagePayload
import org.example.contract.chatroom.MyChatRoomBadgeBroadcastEvent
import org.example.contract.chatroom.MyChatRoomBadgePayload

class ChatMessageEventList private constructor() : AbstractOutboxEventList() {

    companion object {

        @JvmStatic
        fun forCacheRefill(message: ChatMessagePayload): ChatMessageEventList =
            of(::ChatMessageEventList, ChatMessageCacheRefillEvent(message))

        @JvmStatic
        fun forSavedMessage(
            message: ChatMessagePayload,
            badge: MyChatRoomBadgePayload,
            clientMessageId: String?,
        ): ChatMessageEventList = of(
            ::ChatMessageEventList,
            OutboxEnvelope(
                ChatMessagePersistEvent(message),
                KafkaMessageType.CHAT_MESSAGE_PERSIST.value,
                KafkaTopic.CHAT_MESSAGE.topicName,
                message.id,
                message.roomId,
                OutboxDispatchType.GENERAL,
                OutboxDomainType.CHAT,
            ),
            OutboxEnvelope(
                ChatMessageBroadcastEvent(message, clientMessageId),
                KafkaMessageType.CHAT_MESSAGE_BROADCAST.value,
                KafkaTopic.CHAT_MESSAGE_BROADCAST.topicName,
                message.id,
                message.roomId,
                OutboxDispatchType.BROADCAST,
                OutboxDomainType.CHAT,
            ),
            OutboxEnvelope(
                MyChatRoomBadgeBroadcastEvent(badge),
                KafkaMessageType.CHAT_ROOM_BADGE_BROADCAST.value,
                KafkaTopic.CHAT_ROOM_BROADCAST.topicName,
                badge.id,
                badge.id,
                OutboxDispatchType.BROADCAST,
                OutboxDomainType.CHAT,
            ),
        )
    }
}
