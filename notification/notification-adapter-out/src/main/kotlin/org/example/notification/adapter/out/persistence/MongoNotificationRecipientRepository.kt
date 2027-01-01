package org.example.notification.adapter.out.persistence

import org.bson.types.ObjectId
import java.time.Instant
import java.util.UUID

interface MongoNotificationRecipientRepository {

    fun listLatest(receiverId: UUID?, limit: Int): List<MongoNotificationRecipient>

    fun listHistoricalBefore(
        receiverId: UUID?,
        lastId: ObjectId?,
        lastDeliveredAt: Instant?,
        limit: Int,
    ): List<MongoNotificationRecipient>

    fun saveAllBulk(recipients: List<MongoNotificationRecipient>?)

    fun markAsRead(notificationId: ObjectId?, receiverId: UUID?, readAt: Instant?): Long
}
