package org.example.notification.application.port.out

import org.example.notification.domain.model.Notification
import org.example.notification.domain.model.NotificationRecipient
import java.util.UUID

interface NotificationPersistencePort {

    fun listLatestRecipients(receiverId: UUID?, limit: Int): List<NotificationRecipient>

    fun listRecipientsBefore(
        receiverId: UUID?,
        lastRecipientId: String?,
        lastDeliveredAtMs: Long?,
        limit: Int,
    ): List<NotificationRecipient>

    fun findByIds(ids: Set<String>): List<Notification>

    fun save(notification: Notification): Notification

    fun saveRecipients(recipients: List<NotificationRecipient>?)

    fun markAsRead(notificationId: String, receiverId: UUID?): Boolean
}
