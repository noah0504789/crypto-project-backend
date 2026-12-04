package org.example.notification.adapter.out.id;

import org.bson.types.ObjectId;
import org.example.common.id.ObjectIdGenerator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ObjectIdPriceAlertNotificationIdGeneratorAdapterUnitTest {

    private final ObjectIdPriceAlertNotificationIdGeneratorAdapter sut = new ObjectIdPriceAlertNotificationIdGeneratorAdapter(new ObjectIdGenerator());

    private final UUID receiverId = UUID.fromString("00000000-0000-0000-0000-000000000001");

    @Test
    @DisplayName("같은 이벤트 ID 는 다시 소비해도 같은 알림 ID 가 된다")
    void notificationIdIsDeterministic() {
        String first = sut.notificationId("event-1");

        assertThat(sut.notificationId("event-1")).isEqualTo(first);
        assertThat(sut.notificationId("event-2")).isNotEqualTo(first);
        assertThat(ObjectId.isValid(first)).isTrue();
    }

    @Test
    @DisplayName("수신자 ID 는 알림 ID 와 수신자 ID 로 정해진다")
    void recipientIdIsDeterministic() {
        String notificationId = sut.notificationId("event-1");
        String first = sut.recipientId(notificationId, receiverId);

        assertThat(sut.recipientId(notificationId, receiverId)).isEqualTo(first);
        assertThat(sut.recipientId(notificationId, UUID.randomUUID())).isNotEqualTo(first);
        assertThat(sut.recipientId(sut.notificationId("event-2"), receiverId)).isNotEqualTo(first);
        assertThat(ObjectId.isValid(first)).isTrue();
    }
}
