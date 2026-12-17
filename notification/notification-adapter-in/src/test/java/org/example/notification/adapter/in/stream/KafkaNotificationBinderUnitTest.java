package org.example.notification.adapter.in.stream;

import org.example.notification.application.port.in.NotificationDlqHandler;
import org.example.common.event.RecoverableEvent;
import org.example.common.enums.KafkaHeaderKey;
import org.example.common.dlq.application.port.in.DlqRecordUseCase;
import org.example.common.inbox.exception.DuplicateInboxException;
import org.example.marketdetection.contract.event.PriceAlertDetectedEvent;
import org.example.notification.application.port.in.PriceAlertNotificationCommandUseCase;
import org.example.notification.application.service.command.PriceAlertNotificationCreateCommand;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.messaging.Message;
import org.springframework.messaging.support.MessageBuilder;

import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

import static org.mockito.Mockito.never;
import static java.util.Map.entry;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class KafkaNotificationBinderUnitTest {

    private static final String EVENT_ID = "event-1";

    @Test
    @DisplayName("가격 알림 event_id 중복은 Kafka 재시도 없이 성공으로 종료한다")
    void priceAlertDetectedEventConsumerSkipsDuplicate() {
        PriceAlertNotificationCommandUseCase useCase =
                mock(PriceAlertNotificationCommandUseCase.class);
        KafkaNotificationBinder binder = new KafkaNotificationBinder();
        Consumer<Message<PriceAlertDetectedEvent>> consumer =
                binder.priceAlertDetectedEventConsumer(useCase);
        PriceAlertDetectedEvent event = PriceAlertDetectedEvent.builder()
                .code("KRW-BTC")
                .price(110.0)
                .occurredAtMs(1_000L)
                .avgInterval(3)
                .avgPrice(100.0)
                .changeRate(0.1)
                .threshold("PERCENT_3")
                .build();
        doThrow(new DuplicateInboxException(
                "notification.price-alert-detected",
                EVENT_ID,
                new RuntimeException("duplicate")
        )).when(useCase).create(any(PriceAlertNotificationCreateCommand.class));

        Message<PriceAlertDetectedEvent> message = MessageBuilder.withPayload(event)
                .setHeader("event_id", EVENT_ID.getBytes(StandardCharsets.UTF_8))
                .build();

        assertThatCode(() -> consumer.accept(message))
                .doesNotThrowAnyException();

        ArgumentCaptor<PriceAlertNotificationCreateCommand> commandCaptor =
                ArgumentCaptor.forClass(PriceAlertNotificationCreateCommand.class);
        verify(useCase).create(commandCaptor.capture());
        assertThat(commandCaptor.getValue().eventId()).isEqualTo(EVENT_ID);
        assertThat(commandCaptor.getValue().occurredAtMs()).isEqualTo(1_000L);
        assertThat(commandCaptor.getValue().typedPayload().toMap())
                .containsOnly(
                        entry("code", "KRW-BTC"),
                        entry("price", 110.0),
                        entry("occurredAtMs", 1_000L),
                        entry("avgInterval", 3),
                        entry("avgPrice", 100.0),
                        entry("changeRate", 0.1),
                        entry("threshold", "PERCENT_3"));
    }

    @Test
    @DisplayName("DLQ 이벤트 재처리에 성공하면 DLQ 기록을 완료로 남긴다")
    void notificationDlqEventConsumerCompletes() {
        NotificationDlqHandler handler = mock(NotificationDlqHandler.class);
        DlqRecordUseCase dlqRecord = mock(DlqRecordUseCase.class);
        RecoverableEvent<NotificationDlqHandler> event = mock(RecoverableEvent.class);

        new KafkaNotificationBinder().notificationDlqEventConsumer(handler, dlqRecord).accept(dlqMessage(event));

        verify(event).handle(handler);
        verify(dlqRecord).complete("dlq-1");
    }

    @Test
    @DisplayName("DLQ 이벤트 재처리가 실패하면 실패로 기록하고 소비는 끝낸다")
    void notificationDlqEventConsumerRecordsFailure() {
        NotificationDlqHandler handler = mock(NotificationDlqHandler.class);
        DlqRecordUseCase dlqRecord = mock(DlqRecordUseCase.class);
        RecoverableEvent<NotificationDlqHandler> event = mock(RecoverableEvent.class);
        doThrow(new RuntimeException("mongo down")).when(event).handle(handler);

        assertThatCode(() -> new KafkaNotificationBinder().notificationDlqEventConsumer(handler, dlqRecord).accept(dlqMessage(event)))
                .doesNotThrowAnyException();

        verify(dlqRecord).fail("dlq-1", "mongo down");
        verify(dlqRecord, never()).complete(any());
    }

    private static Message<RecoverableEvent<NotificationDlqHandler>> dlqMessage(RecoverableEvent<NotificationDlqHandler> event) {
        return MessageBuilder.withPayload(event)
                .setHeader(KafkaHeaderKey.DLQ_ID.value(), "dlq-1")
                .setHeader(KafkaHeaderKey.TRANSACTION_ID.value(), "tx-1")
                .build();
    }
}
