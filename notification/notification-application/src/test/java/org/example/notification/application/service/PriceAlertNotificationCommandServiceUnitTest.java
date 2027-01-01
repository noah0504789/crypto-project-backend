package org.example.notification.application.service;

import org.example.common.event.TypedKey;
import org.example.common.event.TypedPayload;
import org.example.common.inbox.application.port.out.InboxRecordPort;
import org.example.common.inbox.exception.DuplicateInboxException;
import org.example.common.outbox.application.port.out.OutboxEventListPublishPort;
import org.example.common.outbox.domain.event.AbstractOutboxEventList;
import org.example.common.outbox.exception.TemporaryOutboxPersistenceException;
import org.example.common.time.Clock;
import org.example.notification.application.event.NotificationEventList;
import org.example.notification.application.event.NotificationSaveEvent;
import org.example.notification.application.event.payload.NotificationRecipientPayload;
import org.example.notification.application.exception.NotificationPersistException;
import org.example.notification.application.port.out.PriceAlertNotificationIdGeneratorPort;
import org.example.notification.application.port.out.PriceAlertRecipientQueryPort;
import org.example.notification.application.service.command.PriceAlertNotificationCreateCommand;
import org.example.notification.application.service.properties.PriceAlertNotificationProperties;
import org.example.notification.contract.event.PriceAlertPayload;
import org.example.notification.contract.event.WebNotificationBroadcastEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class PriceAlertNotificationCommandServiceUnitTest {

    private static final String NOTIFICATION_ID = "notification-1";
    private static final String RECIPIENT_ID_1 = "recipient-1";
    private static final String RECIPIENT_ID_2 = "recipient-2";
    private static final String EVENT_ID = "event-1";
    private static final String CODE = "KRW-BTC";
    private static final Double CHANGE_RATE = 0.05;
    private static final Double PRICE = 105D;
    private static final Double AVG_PRICE = 100D;
    private static final Integer AVG_INTERVAL = 5;
    private static final String THRESHOLD = "3";
    private static final LocalDateTime CREATED_AT = LocalDateTime.of(2026, 1, 1, 10, 0);
    private static final long CREATED_AT_MS = 1767229200000L;
    private static final PriceAlertPayload PRICE_ALERT_PAYLOAD =
            new PriceAlertPayload(CODE, PRICE, AVG_PRICE, AVG_INTERVAL, CHANGE_RATE, THRESHOLD, CREATED_AT_MS);
    private static final Duration MAX_EVENT_AGE = Duration.ofSeconds(10);
    private static final int CHUNK_SIZE = 500;
    private static final UUID RECEIVER_ID_1 = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID RECEIVER_ID_2 = UUID.fromString("00000000-0000-0000-0000-000000000002");

    @Mock
    private Clock clock;

    @Mock
    private PriceAlertNotificationIdGeneratorPort idGeneratorPort;

    @Mock
    private PriceAlertRecipientQueryPort priceAlertRecipientQueryPort;

    @Mock
    private OutboxEventListPublishPort outboxEventListPublishPort;

    @Mock
    private InboxRecordPort inboxRecordPort;

    private PriceAlertNotificationCommandService sut;

    @BeforeEach
    void setUp() {
        sut = new PriceAlertNotificationCommandService(
                clock,
                idGeneratorPort,
                priceAlertRecipientQueryPort,
                outboxEventListPublishPort,
                inboxRecordPort,
                new PriceAlertNotificationProperties(MAX_EVENT_AGE, CHUNK_SIZE)
        );
    }

    @Nested
    @DisplayName("create")
    class CreateTest {

        @Test
        @DisplayName("이미 처리한 event_id면 예외를 전파하고 알림과 Outbox 이벤트를 만들지 않는다")
        void create_should_throw_duplicate_event() {
            doThrow(new DuplicateInboxException(
                    PriceAlertNotificationCreateCommand.CONSUMER_NAME,
                    EVENT_ID,
                    new RuntimeException("duplicate")
            )).when(inboxRecordPort).record(PriceAlertNotificationCreateCommand.CONSUMER_NAME, EVENT_ID);

            assertThatThrownBy(() -> sut.create(command()))
                    .isInstanceOf(DuplicateInboxException.class);

            verifyNoInteractions(idGeneratorPort);
            verify(priceAlertRecipientQueryPort, never()).findReceiverIds(anyString(), anyString());
            verify(outboxEventListPublishPort, never()).publish(any());
        }

        @Test
        @DisplayName("허용시간이 지난 가격 알림 이벤트는 inbox에 기록하고 알림을 생성하지 않는다")
        void create_should_skip_stale_event_after_saving_inbox() {
            given(clock.nowMs()).willReturn(CREATED_AT_MS + MAX_EVENT_AGE.toMillis() + 1);

            sut.create(command());

            verify(inboxRecordPort).record(PriceAlertNotificationCreateCommand.CONSUMER_NAME, EVENT_ID);
            verifyNoInteractions(idGeneratorPort);
            verify(clock, never()).nowLocalDateTime();
            verify(priceAlertRecipientQueryPort, never()).findReceiverIds(anyString(), anyString());
            verify(outboxEventListPublishPort, never()).publish(any());
        }

        @Test
        @DisplayName("허용시간에 딱 맞게 도착한 이벤트는 처리한다")
        void create_should_accept_event_at_age_limit() {
            givenReceivers(RECEIVER_ID_1);
            givenIds();
            given(clock.nowMs()).willReturn(CREATED_AT_MS + MAX_EVENT_AGE.toMillis());

            sut.create(command());

            verify(outboxEventListPublishPort).publish(any(NotificationEventList.class));
        }

        @Test
        @DisplayName("가격 알림 생성 명령을 처리하면 수신자를 조회하고 저장·전달 이벤트를 발행한다")
        void create_should_create_notification_events_and_publish() {
            givenReceivers(RECEIVER_ID_1, RECEIVER_ID_2);
            givenIds();

            sut.create(command());

            verify(inboxRecordPort).record(PriceAlertNotificationCreateCommand.CONSUMER_NAME, EVENT_ID);
            verify(idGeneratorPort).recipientId(NOTIFICATION_ID, RECEIVER_ID_1);
            verify(idGeneratorPort).recipientId(NOTIFICATION_ID, RECEIVER_ID_2);

            ArgumentCaptor<AbstractOutboxEventList> captor = ArgumentCaptor.forClass(AbstractOutboxEventList.class);
            verify(outboxEventListPublishPort).publish(captor.capture());
            assertThat(captor.getValue()).isInstanceOf(NotificationEventList.class);
            assertThat(captor.getValue().getEventList()).hasSize(3);

            NotificationSaveEvent saveEvent =
                    (NotificationSaveEvent) captor.getValue().getEventList().get(0).getBody();
            assertThat(saveEvent.getPayload().id()).isEqualTo(NOTIFICATION_ID);
            assertThat(saveEvent.getPayload().type()).isEqualTo("PRICE_ALERT");
            assertThat(saveEvent.getPayload().message())
                    .isEqualTo("KRW-BTC 현재가 105원, 최근 5분간 평균가 100원 대비 5.0% 상승했습니다.");
            assertThat(saveEvent.getPayload().payload())
                    .isEqualTo(Map.of("code", CODE, "changeRate", CHANGE_RATE));
            assertThat(saveEvent.getPayload().createdAt()).isEqualTo(CREATED_AT);
            assertThat(saveEvent.getRecipients()).containsExactly(
                    NotificationRecipientPayload.of(RECIPIENT_ID_1, NOTIFICATION_ID, RECEIVER_ID_1, CREATED_AT),
                    NotificationRecipientPayload.of(RECIPIENT_ID_2, NOTIFICATION_ID, RECEIVER_ID_2, CREATED_AT)
            );

            assertThat(captor.getValue().getEventList().subList(1, 3)).allSatisfy(event -> {
                WebNotificationBroadcastEvent webEvent = (WebNotificationBroadcastEvent) event.getBody();
                assertThat(webEvent.notificationId()).isEqualTo(NOTIFICATION_ID);
                assertThat(webEvent.payload().data()).isEqualTo(PRICE_ALERT_PAYLOAD);
            });
        }

        @Test
        @DisplayName("수신자가 없으면 알림 이벤트를 발행하지 않는다")
        void create_should_skip_notification_when_receivers_are_empty() {
            givenReceivers();

            sut.create(command());

            verify(priceAlertRecipientQueryPort).findReceiverIds(CODE, THRESHOLD);
            verifyNoInteractions(idGeneratorPort);
            verify(clock, never()).nowLocalDateTime();
            verify(outboxEventListPublishPort, never()).publish(any());
        }

        @Test
        @DisplayName("수신자 조회가 실패하면 Notification 이벤트를 발행하지 않고 예외를 전파한다")
        void create_should_not_publish_when_find_receivers_fails() {
            RuntimeException exception = new RuntimeException("receiver query failed");
            given(priceAlertRecipientQueryPort.findReceiverIds(CODE, THRESHOLD)).willThrow(exception);

            assertThatThrownBy(() -> sut.create(command())).isSameAs(exception);

            verifyNoInteractions(idGeneratorPort);
            verify(outboxEventListPublishPort, never()).publish(any());
        }

        @Test
        @DisplayName("Outbox 일시 장애가 발생하면 TemporaryOutboxPersistenceException을 그대로 전파한다")
        void create_should_rethrow_temporary_outbox_exception() {
            TemporaryOutboxPersistenceException exception =
                    new TemporaryOutboxPersistenceException("temporary outbox failure", new RuntimeException("temporary"));
            givenReceivers(RECEIVER_ID_1);
            givenIds();
            doThrow(exception).when(outboxEventListPublishPort).publish(any(NotificationEventList.class));

            assertThatThrownBy(() -> sut.create(command())).isSameAs(exception);
        }

        @Test
        @DisplayName("Outbox 일반 장애가 발생하면 NotificationPersistException으로 감싸서 전파한다")
        void create_should_wrap_unexpected_outbox_exception() {
            RuntimeException exception = new RuntimeException("outbox publish failed");
            givenReceivers(RECEIVER_ID_1);
            givenIds();
            doThrow(exception).when(outboxEventListPublishPort).publish(any(NotificationEventList.class));

            assertThatThrownBy(() -> sut.create(command()))
                    .isInstanceOf(NotificationPersistException.class)
                    .hasMessageContaining("failed to publish notification events")
                    .hasCause(exception);
        }

        @Test
        @DisplayName("이벤트 조립이 실패하면 Outbox 발행을 수행하지 않고 예외를 전파한다")
        void create_should_not_publish_when_event_assembly_fails() {
            RuntimeException exception = new RuntimeException("event assembly failed");
            givenReceivers(RECEIVER_ID_1);
            given(idGeneratorPort.notificationId(EVENT_ID)).willReturn(NOTIFICATION_ID);
            given(idGeneratorPort.recipientId(NOTIFICATION_ID, RECEIVER_ID_1)).willThrow(exception);
            given(clock.nowLocalDateTime()).willReturn(CREATED_AT);

            assertThatThrownBy(() -> sut.create(command())).isSameAs(exception);

            verify(outboxEventListPublishPort, never()).publish(any());
        }
    }

    private void givenReceivers(UUID... receiverIds) {
        given(priceAlertRecipientQueryPort.findReceiverIds(CODE, THRESHOLD)).willReturn(List.of(receiverIds));
    }

    private void givenIds() {
        given(idGeneratorPort.notificationId(EVENT_ID)).willReturn(NOTIFICATION_ID);
        given(idGeneratorPort.recipientId(eq(NOTIFICATION_ID), any())).willReturn(RECIPIENT_ID_1, RECIPIENT_ID_2);
        given(clock.nowLocalDateTime()).willReturn(CREATED_AT);
    }

    private PriceAlertNotificationCreateCommand command() {
        TypedPayload typedPayload = TypedPayload.builder()
                .put(new TypedKey<>("code", String.class), CODE)
                .put(new TypedKey<>("changeRate", Double.class), CHANGE_RATE)
                .build();

        return new PriceAlertNotificationCreateCommand(
                EVENT_ID, CODE, PRICE, CREATED_AT_MS, AVG_INTERVAL, AVG_PRICE, CHANGE_RATE, THRESHOLD, typedPayload, "tx-1");
    }
}
