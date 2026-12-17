package org.example.notification.application.service;

import org.example.notification.application.event.NotificationSaveEvent;
import org.example.notification.application.event.dlq.NotificationSaveDlqEvent;
import org.example.notification.application.event.payload.NotificationPayload;
import org.example.notification.application.event.payload.NotificationRecipientPayload;
import org.example.notification.domain.model.Notification;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class NotificationDlqServiceUnitTest {

    private static final String NOTIFICATION_ID = "notification-1";
    private static final LocalDateTime CREATED_AT = LocalDateTime.of(2026, 1, 1, 10, 0);

    private NotificationEventService eventService;
    private NotificationDlqService sut;

    @BeforeEach
    void setUp() {
        eventService = mock(NotificationEventService.class);
        sut = new NotificationDlqService(eventService);
    }

    @Test
    @DisplayName("DLQ 이벤트를 받으면 같은 묶음을 저장 경로로 다시 저장한다")
    void replaysSameChunk() {
        Notification notification = Notification.createPriceAlert(
                NOTIFICATION_ID, "KRW-BTC", 105D, 100D, 5, 0.05, Map.of("code", "KRW-BTC"), CREATED_AT);
        NotificationRecipientPayload recipient = NotificationRecipientPayload.of(
                "recipient-1", NOTIFICATION_ID, new UUID(0, 1), CREATED_AT);
        NotificationSaveDlqEvent event = new NotificationSaveDlqEvent(
                NotificationPayload.from(notification), List.of(recipient), 2, "mongo down");

        sut.handle(event);

        ArgumentCaptor<NotificationSaveEvent> captor = ArgumentCaptor.forClass(NotificationSaveEvent.class);
        verify(eventService).handle(captor.capture(), eq(NOTIFICATION_ID));
        assertThat(captor.getValue().getPayload().id()).isEqualTo(NOTIFICATION_ID);
        assertThat(captor.getValue().getChunkIndex()).isEqualTo(2);
        assertThat(captor.getValue().getRecipients()).containsExactly(recipient);
    }
}
