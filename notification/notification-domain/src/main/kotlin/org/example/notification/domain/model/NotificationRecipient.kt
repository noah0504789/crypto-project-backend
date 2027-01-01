package org.example.notification.domain.model

import java.time.LocalDateTime
import java.util.UUID

class NotificationRecipient private constructor(
    val id: String,
    val notificationId: String,
    val receiverId: UUID,
    val isRead: Boolean,
    val readAt: LocalDateTime?,
    val deliveredAt: LocalDateTime?,
) {

    companion object {

        @JvmStatic
        fun rehydrate(
            id: String,
            notificationId: String,
            receiverId: UUID,
            read: Boolean,
            readAt: LocalDateTime?,
            deliveredAt: LocalDateTime?,
        ): NotificationRecipient = NotificationRecipient(id, notificationId, receiverId, read, readAt, deliveredAt)
    }
}
