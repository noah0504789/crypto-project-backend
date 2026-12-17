package org.example.notification.adapter.out.persistence;

import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.example.common.mongo.exception.MongoTransientFailures;
import org.example.common.time.Clock;
import org.example.notification.application.exception.NotificationPersistException;
import org.example.notification.application.exception.TemporaryNotificationPersistenceException;
import org.example.notification.application.port.out.NotificationPersistencePort;
import org.example.notification.domain.model.Notification;
import org.example.notification.domain.model.NotificationRecipient;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@Repository
@RequiredArgsConstructor
public class MongoNotificationAdapter implements NotificationPersistencePort {

    private final MongoNotificationRepository notificationRepository;
    private final MongoNotificationRecipientRepository notificationRecipientRepository;
    private final Clock clock;

    @Override
    public Notification save(Notification notification) {
        try {
            return notificationRepository.save(MongoNotification.fromDomain(notification)).toDomain();
        } catch (RuntimeException e) {
            throw translate("failed to save notification. id=" + notification.getId(), e);
        }
    }

    @Override
    public void saveRecipients(List<NotificationRecipient> recipients) {
        if (recipients == null || recipients.isEmpty()) {
            return;
        }

        List<MongoNotificationRecipient> documents = recipients.stream()
                .map(MongoNotificationRecipient::fromDomain)
                .toList();

        try {
            notificationRecipientRepository.saveAllBulk(documents);
        } catch (RuntimeException e) {
            throw translate("failed to save notification recipients. size=" + documents.size(), e);
        }
    }

    private static NotificationPersistException translate(String message, RuntimeException e) {
        return MongoTransientFailures.isTransient(e)
                ? new TemporaryNotificationPersistenceException(message, e)
                : new NotificationPersistException(message, e);
    }

    @Override
    public boolean markAsRead(String notificationId, UUID receiverId) {
        if (notificationId == null
                || notificationId.isBlank()
                || !ObjectId.isValid(notificationId)
                || receiverId == null
        ) {
            return false;
        }

        long modifiedCount = notificationRecipientRepository.markAsRead(new ObjectId(notificationId), receiverId, clock.now());

        return modifiedCount > 0;
    }

    @Override
    public List<NotificationRecipient> listLatestRecipients(UUID receiverId, int limit) {
        if (receiverId == null || limit <= 0) {
            return List.of();
        }

        return toDomainRecipients(notificationRecipientRepository.listLatest(receiverId, limit));
    }

    @Override
    public List<NotificationRecipient> listRecipientsBefore(
            UUID receiverId,
            String lastRecipientId,
            Long lastDeliveredAtMs,
            int limit
    ) {
        if (receiverId == null
                || lastRecipientId == null
                || lastRecipientId.isBlank()
                || !ObjectId.isValid(lastRecipientId)
                || lastDeliveredAtMs == null
                || limit <= 0
        ) {
            return List.of();
        }

        ObjectId lastRecipientObjectId = new ObjectId(lastRecipientId);
        Instant lastDeliveredAt = Instant.ofEpochMilli(lastDeliveredAtMs);

        return toDomainRecipients(
                notificationRecipientRepository.listHistoricalBefore(receiverId, lastRecipientObjectId, lastDeliveredAt, limit)
        );
    }

    @Override
    public List<Notification> findByIds(Set<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }

        Set<ObjectId> objectIds = ids.stream()
                .filter(Objects::nonNull)
                .filter(ObjectId::isValid)
                .map(ObjectId::new)
                .collect(Collectors.toSet());

        if (objectIds.isEmpty()) {
            return List.of();
        }

        return notificationRepository.findByIdInAndDeletedFalse(objectIds)
                .stream()
                .map(MongoNotification::toDomain)
                .toList();
    }

    private List<NotificationRecipient> toDomainRecipients(List<MongoNotificationRecipient> mongoRecipients) {
        if (mongoRecipients == null || mongoRecipients.isEmpty()) {
            return List.of();
        }

        return mongoRecipients.stream()
                .map(MongoNotificationRecipient::toDomain)
                .toList();
    }
}
