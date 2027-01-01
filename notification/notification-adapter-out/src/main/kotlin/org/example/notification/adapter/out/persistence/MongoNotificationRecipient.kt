package org.example.notification.adapter.out.persistence

import org.bson.types.ObjectId
import org.example.common.time.ServiceTimeConverter
import org.example.notification.domain.model.NotificationRecipient
import org.springframework.data.mongodb.core.index.CompoundIndex
import org.springframework.data.mongodb.core.index.CompoundIndexes
import org.springframework.data.mongodb.core.mapping.Document
import org.springframework.data.mongodb.core.mapping.MongoId
import java.time.Instant
import java.util.UUID

@Document(collection = "notification_recipient")
@CompoundIndexes(
    CompoundIndex(
        name = "ux_notification_recipient_notification_receiver",
        def = """{"notificationId": 1, "receiverId": 1}""",
        unique = true,
    ),
    CompoundIndex(name = "idx_receiver_delivered", def = """{"receiverId": 1, "deliveredAt": -1}"""),
    CompoundIndex(name = "idx_receiver_read_delivered", def = """{"receiverId": 1, "read": 1, "deliveredAt": -1}"""),
    CompoundIndex(name = "idx_notification", def = """{"notificationId": 1}"""),
)
class MongoNotificationRecipient private constructor(
    @field:MongoId val id: ObjectId,
    val notificationId: ObjectId,
    val receiverId: UUID,
    @get:JvmName("isRead") val read: Boolean = false,
    val readAt: Instant?,
    val deliveredAt: Instant?,
) {

    fun toDomain(): NotificationRecipient = NotificationRecipient.rehydrate(
        id.toHexString(),
        notificationId.toHexString(),
        receiverId,
        read,
        ServiceTimeConverter.toLocalDateTime(readAt),
        ServiceTimeConverter.toLocalDateTime(deliveredAt),
    )

    companion object {

        @JvmStatic
        fun fromDomain(recipient: NotificationRecipient): MongoNotificationRecipient = MongoNotificationRecipient(
            id = ObjectId(recipient.id),
            notificationId = ObjectId(recipient.notificationId),
            receiverId = recipient.receiverId,
            read = recipient.isRead,
            readAt = ServiceTimeConverter.toInstant(recipient.readAt),
            deliveredAt = ServiceTimeConverter.toInstant(recipient.deliveredAt),
        )
    }
}
