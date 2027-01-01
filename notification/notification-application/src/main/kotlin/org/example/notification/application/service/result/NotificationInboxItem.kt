package org.example.notification.application.service.result

import org.example.notification.domain.model.Notification
import org.example.notification.domain.model.NotificationMessagePart
import org.example.notification.domain.model.NotificationRecipient
import org.example.notification.domain.model.NotificationType
import java.time.LocalDateTime

@JvmRecord
data class NotificationInboxItem(
    val notificationId: String,
    val recipientId: String,
    val type: NotificationType,
    val title: String,
    val message: String,
    val messageParts: List<NotificationMessagePart>,
    val link: String?,
    val payload: Map<String, Any>,
    val read: Boolean,
    val readAt: LocalDateTime?,
    val deliveredAt: LocalDateTime?,
    val createdAt: LocalDateTime?,
) {

    companion object {

        fun of(notification: Notification, recipient: NotificationRecipient): NotificationInboxItem =
            NotificationInboxItem(
                notification.id,
                recipient.id,
                notification.type,
                notification.title,
                notification.message,
                notification.messageParts,
                notification.link,
                notification.payload,
                recipient.isRead,
                recipient.readAt,
                recipient.deliveredAt,
                notification.createdAt,
            )
    }
}
