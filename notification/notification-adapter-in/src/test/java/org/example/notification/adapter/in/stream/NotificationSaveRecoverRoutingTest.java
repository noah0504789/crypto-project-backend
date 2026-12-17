package org.example.notification.adapter.in.stream;

import org.example.common.dlq.application.port.out.DlqEventListPublishPort;
import org.example.notification.application.event.NotificationSaveEvent;
import org.example.notification.application.event.dlq.NotificationDlqEventList;
import org.example.notification.application.event.payload.NotificationPayload;
import org.example.notification.application.event.payload.NotificationRecipientPayload;
import org.example.notification.application.exception.TemporaryNotificationPersistenceException;
import org.example.notification.application.port.in.NotificationEventHandler;
import org.example.notification.application.port.out.NotificationCachePort;
import org.example.notification.application.port.out.NotificationPersistencePort;
import org.example.notification.application.service.NotificationEventService;
import org.example.notification.domain.model.Notification;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.retry.annotation.EnableRetry;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.then;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;

/** 실제 재시도 프록시로 저장 실패가 재시도 → DLQ 로 가는지 확인한다. 직접 호출하는 단위 테스트로는 라우팅이 검증되지 않는다. */
@SpringJUnitConfig(NotificationSaveRecoverRoutingTest.Config.class)
@TestPropertySource(properties = {
        "notification.retry.max-attempts=3",
        "notification.retry.backoff-delay-ms=1",
        "notification.retry.backoff-multiplier=2"
})
class NotificationSaveRecoverRoutingTest {

    private static final String NOTIFICATION_ID = "notification-1";
    private static final LocalDateTime CREATED_AT = LocalDateTime.of(2026, 1, 1, 10, 0);

    @Autowired
    private NotificationEventHandler handler;

    @Autowired
    private NotificationPersistencePort persistence;

    @Autowired
    private DlqEventListPublishPort dlq;

    @BeforeEach
    void setUp() {
        reset(persistence, dlq);
    }

    @Test
    @DisplayName("MongoDB 일시 장애는 설정 횟수만큼 재시도한 뒤 DLQ 에 기록되고 소비자로 전파되지 않는다")
    void temporaryFailureIsRetriedThenGoesToDlq() {
        willThrow(new TemporaryNotificationPersistenceException("timeout", null)).given(persistence).saveRecipients(any());

        assertThatCode(() -> handler.handle(saveEvent(), "tx-1")).doesNotThrowAnyException();

        then(persistence).should(times(3)).saveRecipients(any());
        then(dlq).should().publish(any(NotificationDlqEventList.class));
    }

    @Test
    @DisplayName("재시도 대상이 아닌 실패는 재시도 없이 DLQ 에 기록된다")
    void permanentFailureGoesToDlqWithoutRetry() {
        willThrow(new IllegalStateException("bad document")).given(persistence).saveRecipients(any());

        assertThatCode(() -> handler.handle(saveEvent(), "tx-1")).doesNotThrowAnyException();

        then(persistence).should(times(1)).saveRecipients(any());
        then(dlq).should().publish(any(NotificationDlqEventList.class));
    }

    @Test
    @DisplayName("DLQ 기록까지 실패하면 소비자로 예외가 올라가 그 묶음을 건너뛰지 않는다")
    void dlqFailurePropagatesToConsumer() {
        willThrow(new IllegalStateException("bad document")).given(persistence).saveRecipients(any());
        willThrow(new IllegalStateException("dlq down")).given(dlq).publish(any());

        assertThatThrownBy(() -> handler.handle(saveEvent(), "tx-1")).hasMessage("dlq down");
    }

    private static NotificationSaveEvent saveEvent() {
        Notification notification = Notification.createPriceAlert(
                NOTIFICATION_ID, "KRW-BTC", 105D, 100D, 5, 0.05, Map.of("code", "KRW-BTC"), CREATED_AT);
        NotificationRecipientPayload recipient = NotificationRecipientPayload.of(
                "recipient-1", NOTIFICATION_ID, new UUID(0, 1), CREATED_AT);
        return NotificationSaveEvent.from(NotificationPayload.from(notification), List.of(recipient), 0);
    }

    @Configuration
    @EnableRetry
    static class Config {

        @Bean
        NotificationPersistencePort persistence() {
            return mock(NotificationPersistencePort.class);
        }

        @Bean
        DlqEventListPublishPort dlq() {
            return mock(DlqEventListPublishPort.class);
        }

        @Bean
        NotificationEventService notificationEventService(NotificationPersistencePort persistence, DlqEventListPublishPort dlq) {
            return new NotificationEventService(persistence, mock(NotificationCachePort.class), dlq);
        }
    }
}
