package org.example.websocket.gateway.adapter.in.stream;

import lombok.extern.slf4j.Slf4j;
import org.example.common.enums.KafkaHeaderKey;
import org.example.contract.chatmessage.ChatMessageBroadcastEvent;
import org.example.contract.chatmessage.ChatMessagePayload;
import org.example.contract.chatroom.MyChatRoomBadgeBroadcastEvent;
import org.example.contract.chatroom.MyChatRoomBadgePayload;
import org.example.notification.contract.event.WebNotificationBroadcastEvent;
import org.example.notification.contract.event.WebNotificationPayload;
import org.example.websocket.gateway.chatmessage.application.port.in.ChatMessageBroadcastUseCase;
import org.example.websocket.gateway.chatmessage.application.service.command.ChatMessageBroadcastCommand;
import org.example.websocket.gateway.chatroom.application.port.in.MyChatRoomBadgeSendUseCase;
import org.example.websocket.gateway.chatroom.application.service.command.MyChatRoomBadgeCommand;
import org.example.websocket.gateway.notification.application.port.in.WebNotificationSendUseCase;
import org.example.websocket.gateway.notification.application.service.command.WebNotificationCommand;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;

import java.util.function.Consumer;

@Slf4j
@Configuration
public class KafkaWebsocketGatewayBinder {

    @Bean
    public Consumer<Message<ChatMessageBroadcastEvent>> chatMessageBroadcastEventConsumer(ChatMessageBroadcastUseCase chatMessageBroadcastUseCase) {
        return message -> chatMessageBroadcastUseCase.broadcast(
                toCommand(message.getPayload()),
                message.getHeaders().get(KafkaHeaderKey.TRANSACTION_ID.value()) + ""
        );
    }

    @Bean
    public Consumer<Message<MyChatRoomBadgeBroadcastEvent>> myChatRoomBadgeBroadcastEventConsumer(MyChatRoomBadgeSendUseCase myChatRoomBadgeSendUseCase) {
        return message -> myChatRoomBadgeSendUseCase.send(
                toCommand(message.getPayload()),
                message.getHeaders().get(KafkaHeaderKey.TRANSACTION_ID.value()) + ""
        );
    }

    @Bean
    public Consumer<Message<WebNotificationBroadcastEvent>> webNotificationBroadcastEventConsumer(WebNotificationSendUseCase webNotificationSendUseCase) {
        return message -> webNotificationSendUseCase.send(
                toCommand(message.getPayload()),
                message.getHeaders().get(KafkaHeaderKey.TRANSACTION_ID.value()) + ""
        );
    }

    private ChatMessageBroadcastCommand toCommand(ChatMessageBroadcastEvent event) {
        ChatMessagePayload payload = event.payload();

        return new ChatMessageBroadcastCommand(
                payload.id(),
                payload.roomId(),
                payload.writerId(),
                payload.content(),
                payload.createdAt() == null ? 0L : payload.createdAt().toEpochMilli(),
                event.clientMessageId()
        );
    }

    private MyChatRoomBadgeCommand toCommand(MyChatRoomBadgeBroadcastEvent event) {
        MyChatRoomBadgePayload payload = event.payload();

        return new MyChatRoomBadgeCommand(
                payload.id(),
                payload.memberIds(),
                payload.lastMsgContent(),
                payload.lastMsgCreatedAt()
        );
    }

    private WebNotificationCommand toCommand(WebNotificationBroadcastEvent event) {
        WebNotificationPayload payload = event.payload();

        return new WebNotificationCommand(
                event.partitionKey(),
                event.notificationId(),
                payload.type(),
                payload.title(),
                payload.body(),
                payload.createdAtMs(),
                payload.link(),
                payload.messageParts(),
                payload.data()
        );
    }
}
