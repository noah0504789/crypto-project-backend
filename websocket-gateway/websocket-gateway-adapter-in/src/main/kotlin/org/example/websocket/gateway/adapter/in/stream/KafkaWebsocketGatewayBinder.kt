package org.example.websocket.gateway.adapter.`in`.stream

import org.example.common.enums.KafkaHeaderKey
import org.example.contract.chatmessage.ChatMessageBroadcastEvent
import org.example.contract.chatroom.MyChatRoomBadgeBroadcastEvent
import org.example.notification.contract.event.WebNotificationBroadcastEvent
import org.example.websocket.gateway.chatmessage.application.port.`in`.ChatMessageBroadcastUseCase
import org.example.websocket.gateway.chatmessage.application.service.command.ChatMessageBroadcastCommand
import org.example.websocket.gateway.chatroom.application.port.`in`.MyChatRoomBadgeSendUseCase
import org.example.websocket.gateway.chatroom.application.service.command.MyChatRoomBadgeCommand
import org.example.websocket.gateway.notification.application.port.`in`.WebNotificationSendUseCase
import org.example.websocket.gateway.notification.application.service.command.WebNotificationCommand
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.messaging.Message
import java.util.function.Consumer

@Configuration
class KafkaWebsocketGatewayBinder {

    @Bean
    fun chatMessageBroadcastEventConsumer(
        chatMessageBroadcastUseCase: ChatMessageBroadcastUseCase,
    ): Consumer<Message<ChatMessageBroadcastEvent>> = Consumer { message ->
        chatMessageBroadcastUseCase.broadcast(message.payload.toCommand(), message.transactionId())
    }

    @Bean
    fun myChatRoomBadgeBroadcastEventConsumer(
        myChatRoomBadgeSendUseCase: MyChatRoomBadgeSendUseCase,
    ): Consumer<Message<MyChatRoomBadgeBroadcastEvent>> = Consumer { message ->
        myChatRoomBadgeSendUseCase.send(message.payload.toCommand(), message.transactionId())
    }

    @Bean
    fun webNotificationBroadcastEventConsumer(
        webNotificationSendUseCase: WebNotificationSendUseCase,
    ): Consumer<Message<WebNotificationBroadcastEvent>> = Consumer { message ->
        webNotificationSendUseCase.send(message.payload.toCommand(), message.transactionId())
    }

    private fun Message<*>.transactionId(): String = headers[KafkaHeaderKey.TRANSACTION_ID.value()].toString()

    private fun ChatMessageBroadcastEvent.toCommand(): ChatMessageBroadcastCommand {
        val payload = payload()

        return ChatMessageBroadcastCommand(
            messageId = payload.id(),
            roomId = payload.roomId(),
            writerId = payload.writerId(),
            content = payload.content(),
            timestamp = payload.createdAt()?.toEpochMilli() ?: 0L,
            clientMessageId = clientMessageId(),
        )
    }

    private fun MyChatRoomBadgeBroadcastEvent.toCommand(): MyChatRoomBadgeCommand {
        val payload = payload()

        return MyChatRoomBadgeCommand(
            roomId = payload.id(),
            memberIds = payload.memberIds(),
            lastMsgContent = payload.lastMsgContent(),
            lastMsgCreatedAt = payload.lastMsgCreatedAt(),
        )
    }

    private fun WebNotificationBroadcastEvent.toCommand(): WebNotificationCommand {
        val payload = payload()

        return WebNotificationCommand(
            receiverId = partitionKey(),
            notificationId = notificationId(),
            type = payload.type(),
            title = payload.title(),
            body = payload.body(),
            createdAtMs = payload.createdAtMs(),
            link = payload.link(),
            messageParts = payload.messageParts(),
            data = payload.data(),
        )
    }
}
