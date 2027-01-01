package org.example.notification.application.event.payload

import com.fasterxml.jackson.annotation.JsonFormat
import org.example.notification.domain.model.NotificationRecipient
import java.time.LocalDateTime
import java.util.UUID

@JvmRecord
data class NotificationRecipientPayload(
    val id: String,
    val notificationId: String,
    val receiverId: UUID,
    val read: Boolean,
    @field:JsonFormat(pattern = "yyyy/MM/dd HH:mm:ss.SSS")
    val readAt: LocalDateTime?,
    @field:JsonFormat(pattern = "yyyy/MM/dd HH:mm:ss.SSS")
    val deliveredAt: LocalDateTime?,
) {

    fun toDomain(): NotificationRecipient =
        NotificationRecipient.rehydrate(id, notificationId, receiverId, read, readAt, deliveredAt)

    companion object {

        @JvmStatic
        fun of(
            id: String,
            notificationId: String,
            receiverId: UUID,
            deliveredAt: LocalDateTime,
        ): NotificationRecipientPayload =
            NotificationRecipientPayload(id, notificationId, receiverId, false, null, deliveredAt)

        fun forReceivers(
            notificationId: String,
            receiverIds: List<UUID>,
            deliveredAt: LocalDateTime,
            recipientIdOf: (UUID) -> String,
        ): List<NotificationRecipientPayload> =
            receiverIds.map { of(recipientIdOf(it), notificationId, it, deliveredAt) }
    }
}
