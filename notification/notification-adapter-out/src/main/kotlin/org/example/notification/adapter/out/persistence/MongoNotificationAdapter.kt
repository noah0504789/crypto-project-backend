package org.example.notification.adapter.out.persistence

import org.bson.types.ObjectId
import org.example.common.mongo.exception.MongoTransientFailures
import org.example.common.time.Clock
import org.example.notification.application.exception.NotificationPersistException
import org.example.notification.application.exception.TemporaryNotificationPersistenceException
import org.example.notification.application.port.out.NotificationPersistencePort
import org.example.notification.domain.model.Notification
import org.example.notification.domain.model.NotificationRecipient
import org.springframework.stereotype.Repository
import java.time.Instant
import java.util.UUID

@Repository
class MongoNotificationAdapter(
    private val notificationRepository: MongoNotificationRepository,
    private val notificationRecipientRepository: MongoNotificationRecipientRepository,
    private val clock: Clock,
) : NotificationPersistencePort {

    override fun save(notification: Notification): Notification =
        try {
            notificationRepository.save(MongoNotification.fromDomain(notification)).toDomain()
        } catch (e: RuntimeException) {
            throw translate("failed to save notification. id=${notification.id}", e)
        }

    override fun saveRecipients(recipients: List<NotificationRecipient>?) {
        if (recipients.isNullOrEmpty()) return

        val documents = recipients.map { MongoNotificationRecipient.fromDomain(it) }

        try {
            notificationRecipientRepository.saveAllBulk(documents)
        } catch (e: RuntimeException) {
            throw translate("failed to save notification recipients. size=${documents.size}", e)
        }
    }

    override fun markAsRead(notificationId: String, receiverId: UUID?): Boolean {
        if (!ObjectId.isValid(notificationId) || receiverId == null) return false

        return notificationRecipientRepository.markAsRead(ObjectId(notificationId), receiverId, clock.now()) > 0
    }

    override fun listLatestRecipients(receiverId: UUID?, limit: Int): List<NotificationRecipient> {
        if (receiverId == null || limit <= 0) return emptyList()

        return notificationRecipientRepository.listLatest(receiverId, limit).map { it.toDomain() }
    }

    override fun listRecipientsBefore(
        receiverId: UUID?,
        lastRecipientId: String?,
        lastDeliveredAtMs: Long?,
        limit: Int,
    ): List<NotificationRecipient> {
        if (receiverId == null || lastRecipientId == null || lastDeliveredAtMs == null || limit <= 0) return emptyList()
        if (!ObjectId.isValid(lastRecipientId)) return emptyList()

        return notificationRecipientRepository.listHistoricalBefore(
            receiverId,
            ObjectId(lastRecipientId),
            Instant.ofEpochMilli(lastDeliveredAtMs),
            limit,
        ).map { it.toDomain() }
    }

    override fun findByIds(ids: Set<String>): List<Notification> {
        val objectIds = ids.filter { ObjectId.isValid(it) }.map { ObjectId(it) }.toSet()
        if (objectIds.isEmpty()) return emptyList()

        return notificationRepository.findByIdInAndDeletedFalse(objectIds).map { it.toDomain() }
    }

    private fun translate(message: String, e: RuntimeException): NotificationPersistException =
        if (MongoTransientFailures.isTransient(e)) {
            TemporaryNotificationPersistenceException(message, e)
        } else {
            NotificationPersistException(message, e)
        }
}
