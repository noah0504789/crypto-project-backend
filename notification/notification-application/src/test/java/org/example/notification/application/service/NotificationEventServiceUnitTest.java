package org.example.notification.application.service;

import org.example.notification.application.event.NotificationSaveEvent;
import org.example.notification.application.event.payload.NotificationPayload;
import org.example.notification.application.event.payload.NotificationRecipientPayload;
import org.example.notification.application.port.out.NotificationCachePort;
import org.example.notification.application.port.out.NotificationPersistencePort;
import org.example.notification.domain.model.Notification;
import org.example.notification.domain.model.NotificationRecipient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class NotificationEventServiceUnitTest {

    private static final String NOTIFICATION_ID = "notification-1";
    private static final LocalDateTime CREATED_AT = LocalDateTime.of(2026, 1, 1, 10, 0);

    private NotificationPersistencePort persistencePort;
    private NotificationCachePort cachePort;
    private NotificationEventService sut;

    @BeforeEach
    void setUp() {
        persistencePort = mock(NotificationPersistencePort.class);
        cachePort = mock(NotificationCachePort.class);
        sut = new NotificationEventService(persistencePort, cachePort);
    }

    @Test
    @DisplayName("묶음 하나를 받으면 알림 본문과 그 묶음의 수신자만 저장한다")
    void savesNotificationAndChunkRecipients() {
        NotificationSaveEvent event = saveEvent(1);

        sut.handle(event, "tx-1");

        ArgumentCaptor<Notification> notification = ArgumentCaptor.forClass(Notification.class);
        verify(persistencePort).save(notification.capture());
        assertThat(notification.getValue().getId()).isEqualTo(NOTIFICATION_ID);

        ArgumentCaptor<List<NotificationRecipient>> recipients = ArgumentCaptor.forClass(List.class);
        verify(persistencePort).saveRecipients(recipients.capture());
        assertThat(recipients.getValue()).extracting(NotificationRecipient::getId).containsExactly("recipient-2");
    }

    @Test
    @DisplayName("캐시 warm-up 이 실패해도 저장은 끝난다")
    void warmUpFailureDoesNotFailSave() {
        doThrow(new RuntimeException("redis down")).when(cachePort).warmUpAll(any());

        sut.handle(saveEvent(0), "tx-1");

        verify(persistencePort).saveRecipients(any());
    }

    private NotificationSaveEvent saveEvent(int chunkIndex) {
        Notification notification = Notification.createPriceAlert(
                NOTIFICATION_ID, "KRW-BTC", 105D, 100D, 5, 0.05, Map.of("code", "KRW-BTC"), CREATED_AT);
        NotificationRecipientPayload recipient = NotificationRecipientPayload.of(
                "recipient-" + (chunkIndex + 1), NOTIFICATION_ID, new UUID(0, chunkIndex + 1), CREATED_AT);
        return NotificationSaveEvent.from(NotificationPayload.from(notification), List.of(recipient), chunkIndex);
    }
}
