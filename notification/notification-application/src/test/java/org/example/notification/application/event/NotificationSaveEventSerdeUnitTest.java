package org.example.notification.application.event;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.example.notification.application.event.payload.NotificationPayload;
import org.example.notification.application.event.payload.NotificationRecipientPayload;
import org.example.notification.domain.model.Notification;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class NotificationSaveEventSerdeUnitTest {

    private final ObjectMapper objectMapper = JsonMapper.builder().findAndAddModules().build();

    @Test
    @DisplayName("직렬화 후 역직렬화해도 묶음 번호·수신자·파티션 키가 유지된다")
    void roundTripKeepsChunk() throws Exception {
        LocalDateTime createdAt = LocalDateTime.of(2026, 1, 1, 10, 0);
        Notification notification = Notification.createPriceAlert(
                "notification-1", "KRW-BTC", 105D, 100D, 5, 0.05, Map.of("code", "KRW-BTC"), createdAt);
        NotificationSaveEvent original = NotificationSaveEvent.from(
                NotificationPayload.from(notification),
                List.of(NotificationRecipientPayload.of("recipient-1", "notification-1", new UUID(0, 1), createdAt)),
                3
        );

        NotificationSaveEvent restored =
                objectMapper.readValue(objectMapper.writeValueAsString(original), NotificationSaveEvent.class);

        assertThat(restored.getChunkIndex()).isEqualTo(3);
        assertThat(restored.getPartitionKey()).isEqualTo("notification-1:3");
        assertThat(restored.getRecipients()).isEqualTo(original.getRecipients());
        assertThat(restored.getPayload().id()).isEqualTo("notification-1");
    }

    @Test
    @DisplayName("배포 전에 발행된 chunkIndex 없는 이벤트도 0 번 묶음으로 읽는다")
    void readsLegacyEventWithoutChunkIndex() throws Exception {
        LocalDateTime createdAt = LocalDateTime.of(2026, 1, 1, 10, 0);
        Notification notification = Notification.createPriceAlert(
                "notification-1", "KRW-BTC", 105D, 100D, 5, 0.05, Map.of("code", "KRW-BTC"), createdAt);
        NotificationSaveEvent current = NotificationSaveEvent.from(
                NotificationPayload.from(notification),
                List.of(NotificationRecipientPayload.of("recipient-1", "notification-1", new UUID(0, 1), createdAt)),
                0
        );
        com.fasterxml.jackson.databind.node.ObjectNode legacy = objectMapper.valueToTree(current);
        legacy.remove("chunkIndex");

        NotificationSaveEvent restored = objectMapper.treeToValue(legacy, NotificationSaveEvent.class);

        assertThat(restored.getChunkIndex()).isZero();
        assertThat(restored.getRecipients()).hasSize(1);
    }
}
