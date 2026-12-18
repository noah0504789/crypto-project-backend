package org.example.websocket.gateway.adapter.in.stream;

import org.example.common.enums.KafkaHeaderKey;
import org.example.contract.chatmessage.ChatMessageBroadcastEvent;
import org.example.contract.chatmessage.ChatMessagePayload;
import org.example.contract.chatroom.MyChatRoomBadgeBroadcastEvent;
import org.example.contract.chatroom.MyChatRoomBadgePayload;
import org.example.notification.contract.event.PriceAlertPayload;
import org.example.notification.contract.event.WebNotificationBroadcastEvent;
import org.example.notification.contract.event.WebNotificationPayload;
import org.example.websocket.gateway.chatmessage.application.port.in.ChatMessageBroadcastUseCase;
import org.example.websocket.gateway.chatmessage.application.service.command.ChatMessageBroadcastCommand;
import org.example.websocket.gateway.chatroom.application.port.in.MyChatRoomBadgeSendUseCase;
import org.example.websocket.gateway.chatroom.application.service.command.MyChatRoomBadgeCommand;
import org.example.websocket.gateway.notification.application.port.in.WebNotificationSendUseCase;
import org.example.websocket.gateway.notification.application.service.command.WebNotificationCommand;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.Message;
import org.springframework.messaging.support.MessageBuilder;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.mockito.BDDMockito.then;

@ExtendWith(MockitoExtension.class)
class KafkaWebsocketGatewayBinderUnitTest {

    private static final String TX_ID = "tx-1";

    private final KafkaWebsocketGatewayBinder sut = new KafkaWebsocketGatewayBinder();

    @Mock
    private ChatMessageBroadcastUseCase chatMessageBroadcastUseCase;

    @Mock
    private MyChatRoomBadgeSendUseCase myChatRoomBadgeSendUseCase;

    @Mock
    private WebNotificationSendUseCase webNotificationSendUseCase;

    @Test
    @DisplayName("채팅 브로드캐스트 이벤트를 command로 바꾸고 생성 시각을 epoch millis로 넘긴다")
    void chatMessageBroadcast_mapsToCommand() {
        // given
        Instant createdAt = Instant.ofEpochMilli(1_757_000_000_123L);
        ChatMessageBroadcastEvent event = new ChatMessageBroadcastEvent(
                new ChatMessagePayload("message-1", "room-1", "writer-1", "안녕", createdAt),
                "client-message-1"
        );

        // when
        sut.chatMessageBroadcastEventConsumer(chatMessageBroadcastUseCase).accept(message(event));

        // then
        then(chatMessageBroadcastUseCase).should().broadcast(
                new ChatMessageBroadcastCommand("message-1", "room-1", "writer-1", "안녕", 1_757_000_000_123L, "client-message-1"),
                TX_ID
        );
    }

    @Test
    @DisplayName("채팅 메시지 생성 시각이 없으면 0으로 넘긴다")
    void chatMessageBroadcast_mapsNullCreatedAtToZero() {
        // given
        ChatMessageBroadcastEvent event = new ChatMessageBroadcastEvent(
                new ChatMessagePayload("message-1", "room-1", "writer-1", "안녕", null),
                "client-message-1"
        );

        // when
        sut.chatMessageBroadcastEventConsumer(chatMessageBroadcastUseCase).accept(message(event));

        // then
        then(chatMessageBroadcastUseCase).should().broadcast(
                new ChatMessageBroadcastCommand("message-1", "room-1", "writer-1", "안녕", 0L, "client-message-1"),
                TX_ID
        );
    }

    @Test
    @DisplayName("채팅방 뱃지 이벤트를 command로 바꾼다")
    void myChatRoomBadgeBroadcast_mapsToCommand() {
        // given
        Instant lastMsgCreatedAt = Instant.ofEpochMilli(1_757_000_000_000L);
        MyChatRoomBadgeBroadcastEvent event = new MyChatRoomBadgeBroadcastEvent(
                MyChatRoomBadgePayload.ofLastMessage("room-1", Set.of("member-1", "member-2"), "안녕", lastMsgCreatedAt)
        );

        // when
        sut.myChatRoomBadgeBroadcastEventConsumer(myChatRoomBadgeSendUseCase).accept(message(event));

        // then
        then(myChatRoomBadgeSendUseCase).should().send(
                new MyChatRoomBadgeCommand("room-1", Set.of("member-1", "member-2"), "안녕", lastMsgCreatedAt),
                TX_ID
        );
    }

    @Test
    @DisplayName("웹 알림 이벤트의 partitionKey를 수신자로, notificationId와 본문을 command로 넘긴다")
    void webNotificationBroadcast_mapsToCommand() {
        // given
        PriceAlertPayload data = new PriceAlertPayload("KRW-BTC", 105D, 100D, 5, 0.05, "PERCENT_5", 1_757_000_000_000L);
        WebNotificationPayload payload = new WebNotificationPayload(
                "PRICE_ALERT", "가격 알림", "KRW-BTC 가격이 변동했습니다.", 1_000L, "/price-alerts", data);
        WebNotificationBroadcastEvent event = WebNotificationBroadcastEvent.of(payload, "notification-id", "receiver-id");

        // when
        sut.webNotificationBroadcastEventConsumer(webNotificationSendUseCase).accept(message(event));

        // then
        then(webNotificationSendUseCase).should().send(
                new WebNotificationCommand(
                        "receiver-id", "notification-id", "PRICE_ALERT", "가격 알림", "KRW-BTC 가격이 변동했습니다.",
                        1_000L, "/price-alerts", List.of(), data),
                TX_ID
        );
    }

    private <T> Message<T> message(T payload) {
        return MessageBuilder.withPayload(payload)
                .setHeader(KafkaHeaderKey.TRANSACTION_ID.value(), TX_ID)
                .build();
    }
}
