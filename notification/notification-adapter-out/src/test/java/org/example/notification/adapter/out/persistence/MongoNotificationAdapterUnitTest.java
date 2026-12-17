package org.example.notification.adapter.out.persistence;

import org.example.notification.application.exception.TemporaryNotificationPersistenceException;
import org.example.notification.application.exception.NotificationPersistException;
import com.mongodb.MongoTimeoutException;
import org.bson.types.ObjectId;
import org.example.common.time.Clock;
import org.example.common.time.ServiceTimeConverter;
import org.example.notification.domain.model.Notification;
import org.example.notification.domain.model.NotificationRecipient;
import org.example.notification.domain.model.NotificationType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MongoNotificationAdapterUnitTest {

    @Mock
    private MongoNotificationRepository notificationRepository;

    @Mock
    private MongoNotificationRecipientRepository notificationRecipientRepository;

    @Mock
    private Clock clock;

    @InjectMocks
    private MongoNotificationAdapter sut;

    private final UUID receiverId = UUID.fromString("00000000-0000-0000-0000-000000000001");

    private final ObjectId notificationId1 = new ObjectId("65f000000000000000000001");
    private final ObjectId notificationId2 = new ObjectId("65f000000000000000000002");

    private final ObjectId recipientId1 = new ObjectId("66f000000000000000000001");
    private final ObjectId recipientId2 = new ObjectId("66f000000000000000000002");

    private final LocalDateTime createdAt1 = LocalDateTime.of(2026, 6, 23, 10, 0);

    private final LocalDateTime deliveredAt1 = LocalDateTime.of(2026, 6, 23, 10, 1);
    private final LocalDateTime deliveredAt2 = LocalDateTime.of(2026, 6, 23, 11, 1);

    @Nested
    @DisplayName("save")
    class SaveTest {

        @Test
        @DisplayName("알림 원본을 저장하고 저장된 Notification 도메인을 반환한다")
        void save() {
            Notification notification = notification(
                    notificationId1.toHexString(),
                    "가격 알림",
                    "KRW-BTC이 7.0% 이상 상승했습니다.",
                    createdAt1
            );

            MongoNotification saved = MongoNotification.fromDomain(notification);

            when(notificationRepository.save(any(MongoNotification.class)))
                    .thenReturn(saved);

            Notification result = sut.save(notification);

            assertEquals(notificationId1.toHexString(), result.getId());
            assertEquals(NotificationType.PRICE_ALERT, result.getType());
            assertEquals("가격 알림", result.getTitle());
            assertEquals("KRW-BTC이 7.0% 이상 상승했습니다.", result.getMessage());
            assertEquals(createdAt1, result.getCreatedAt());

            verify(notificationRepository).save(any(MongoNotification.class));
            verifyNoInteractions(notificationRecipientRepository);
        }
    }

    @Nested
    @DisplayName("saveRecipients")
    class SaveRecipientsTest {

        @Test
        @DisplayName("MongoDB 일시 장애는 재시도 대상(TemporaryNotificationPersistenceException)으로 번역한다")
        void translatesTransientFailure() {
            doThrow(new MongoTimeoutException("timeout")).when(notificationRecipientRepository).saveAllBulk(any());

            assertThrows(TemporaryNotificationPersistenceException.class,
                    () -> sut.saveRecipients(List.of(mongoRecipient(recipientId1, notificationId1, false, deliveredAt1).toDomain())));
        }

        @Test
        @DisplayName("일시 장애가 아닌 실패는 재시도 대상이 아닌 NotificationPersistException 으로 번역한다")
        void translatesPermanentFailure() {
            doThrow(new IllegalStateException("bad document")).when(notificationRecipientRepository).saveAllBulk(any());

            NotificationPersistException thrown = assertThrows(NotificationPersistException.class,
                    () -> sut.saveRecipients(List.of(mongoRecipient(recipientId1, notificationId1, false, deliveredAt1).toDomain())));
            assertFalse(thrown instanceof TemporaryNotificationPersistenceException);
        }

        @Test
        @DisplayName("수신자 알림 목록을 벌크 저장한다")
        void saveRecipients() {
            MongoNotificationRecipient recipient1 = mongoRecipient(
                    recipientId1,
                    notificationId1,
                    false,
                    deliveredAt1
            );

            MongoNotificationRecipient recipient2 = mongoRecipient(
                    recipientId2,
                    notificationId2,
                    true,
                    deliveredAt2
            );

            NotificationRecipient domainRecipient1 = recipient1.toDomain();
            NotificationRecipient domainRecipient2 = recipient2.toDomain();

            sut.saveRecipients(List.of(domainRecipient1, domainRecipient2));

            verify(notificationRecipientRepository).saveAllBulk(argThat(documents ->
                    documents.size() == 2
                            && documents.get(0).getNotificationId().equals(notificationId1)
                            && documents.get(1).getNotificationId().equals(notificationId2)
            ));
        }

        @Test
        @DisplayName("수신자 알림 목록이 null이면 벌크 저장하지 않는다")
        void saveRecipientsWhenNull() {
            sut.saveRecipients(null);

            verifyNoInteractions(notificationRecipientRepository);
        }

        @Test
        @DisplayName("수신자 알림 목록이 비어 있으면 벌크 저장하지 않는다")
        void saveRecipientsWhenEmpty() {
            sut.saveRecipients(List.of());

            verifyNoInteractions(notificationRecipientRepository);
        }
    }

    @Test
    void listsLatestAndHistoricalRecipientsInRepositoryOrder() {
        var recent = mongoRecipient(recipientId2, notificationId2, false, deliveredAt2);
        var earlier = mongoRecipient(recipientId1, notificationId1, true, deliveredAt1);
        when(notificationRecipientRepository.listLatest(receiverId, 2)).thenReturn(List.of(recent, earlier));
        when(notificationRecipientRepository.listHistoricalBefore(receiverId, recipientId2,
                ServiceTimeConverter.toInstant(deliveredAt2), 2)).thenReturn(List.of(earlier));

        assertEquals(List.of(recipientId2.toHexString(), recipientId1.toHexString()),
                sut.listLatestRecipients(receiverId, 2).stream().map(NotificationRecipient::getId).toList());
        assertEquals(recipientId1.toHexString(), sut.listRecipientsBefore(receiverId, recipientId2.toHexString(),
                ServiceTimeConverter.toEpochMillis(deliveredAt2), 2).get(0).getId());
    }

    @Test
    void invalidPageInputsSkipRepository() {
        assertTrue(sut.listLatestRecipients(null, 10).isEmpty());
        assertTrue(sut.listLatestRecipients(receiverId, 0).isEmpty());
        assertTrue(sut.listRecipientsBefore(receiverId, "invalid", 0L, 10).isEmpty());
        assertTrue(sut.listRecipientsBefore(receiverId, recipientId1.toHexString(), null, 10).isEmpty());
        verifyNoInteractions(notificationRecipientRepository);
    }

    @Nested
    @DisplayName("markAsRead")
    class MarkAsReadTest {

        @Test
        @DisplayName("알림을 읽음 처리하면 Recipient를 read=true로 수정한다")
        void markAsRead() {
            Instant now = Instant.parse("2026-06-23T01:00:00Z");

            when(clock.now()).thenReturn(now);
            when(notificationRecipientRepository.markAsRead(notificationId1, receiverId, now))
                    .thenReturn(1L);

            boolean result = sut.markAsRead(notificationId1.toHexString(), receiverId);

            assertTrue(result);

            verify(clock).now();
            verify(notificationRecipientRepository).markAsRead(notificationId1, receiverId, now);
            verifyNoInteractions(notificationRepository);
        }

        @Test
        @DisplayName("읽음 처리 대상이 없으면 false를 반환한다")
        void markAsReadWhenNotModified() {
            Instant now = Instant.parse("2026-06-23T01:00:00Z");

            when(clock.now()).thenReturn(now);
            when(notificationRecipientRepository.markAsRead(notificationId1, receiverId, now))
                    .thenReturn(0L);

            boolean result = sut.markAsRead(notificationId1.toHexString(), receiverId);

            assertFalse(result);

            verify(clock).now();
            verify(notificationRecipientRepository).markAsRead(notificationId1, receiverId, now);
            verifyNoInteractions(notificationRepository);
        }

        @Test
        @DisplayName("notificationId가 유효하지 않으면 false를 반환한다")
        void markAsReadWhenNotificationIdIsInvalid() {
            boolean result = sut.markAsRead("invalid-object-id", receiverId);

            assertFalse(result);

            verifyNoInteractions(clock);
            verifyNoInteractions(notificationRecipientRepository);
            verifyNoInteractions(notificationRepository);
        }

        @Test
        @DisplayName("receiverId가 null이면 false를 반환한다")
        void markAsReadWhenReceiverIdIsNull() {
            boolean result = sut.markAsRead(notificationId1.toHexString(), null);

            assertFalse(result);

            verifyNoInteractions(clock);
            verifyNoInteractions(notificationRecipientRepository);
            verifyNoInteractions(notificationRepository);
        }
    }

    private Notification notification(
            String notificationId,
            String title,
            String message,
            LocalDateTime createdAt
    ) {
        return Notification.rehydrate(
                notificationId,
                NotificationType.PRICE_ALERT,
                title,
                message,
                List.of(),
                null,
                Map.of(),
                false,
                null,
                createdAt
        );
    }

    private MongoNotificationRecipient mongoRecipient(
            ObjectId recipientId,
            ObjectId notificationId,
            boolean read,
            LocalDateTime deliveredAt
    ) {
        NotificationRecipient recipient = NotificationRecipient.rehydrate(
                recipientId.toHexString(),
                notificationId.toHexString(),
                receiverId,
                read,
                read ? deliveredAt.plusMinutes(1) : null,
                deliveredAt
        );

        return MongoNotificationRecipient.fromDomain(recipient);
    }
}
