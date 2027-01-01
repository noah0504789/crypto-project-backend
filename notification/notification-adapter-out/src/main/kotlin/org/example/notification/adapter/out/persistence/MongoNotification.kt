package org.example.notification.adapter.out.persistence

import org.bson.types.ObjectId
import org.example.common.time.ServiceTimeConverter
import org.example.notification.domain.model.Notification
import org.example.notification.domain.model.NotificationType
import org.springframework.data.mongodb.core.index.CompoundIndex
import org.springframework.data.mongodb.core.index.CompoundIndexes
import org.springframework.data.mongodb.core.mapping.Document
import org.springframework.data.mongodb.core.mapping.MongoId
import java.time.Instant

// 필드가 빠진 옛 문서도 읽도록 비어 있을 수 있는 값은 null 을 허용하거나 기본값을 둔다.
@Document(collection = "notification")
@CompoundIndexes(
    CompoundIndex(name = "idx_deleted_created", def = """{"deleted": 1, "createdAt": -1}"""),
    CompoundIndex(name = "idx_type_deleted_created", def = """{"type": 1, "deleted": 1, "createdAt": -1}"""),
)
class MongoNotification private constructor(
    @field:MongoId val id: ObjectId,
    val type: NotificationType,
    val title: String,
    val message: String,
    val messageParts: List<MongoNotificationMessagePart>?,
    val link: String?,
    val payload: Map<String, Any>?,
    val deleted: Boolean = false,
    val deletedAt: Instant?,
    val createdAt: Instant?,
) {

    fun toDomain(): Notification = Notification.rehydrate(
        id.toHexString(),
        type,
        title,
        message,
        messageParts?.map { it.toDomain() },
        link,
        payload,
        deleted,
        ServiceTimeConverter.toLocalDateTime(deletedAt),
        ServiceTimeConverter.toLocalDateTime(createdAt),
    )

    companion object {

        @JvmStatic
        fun fromDomain(notification: Notification): MongoNotification = MongoNotification(
            id = ObjectId(notification.id),
            type = notification.type,
            title = notification.title,
            message = notification.message,
            messageParts = notification.messageParts.map { MongoNotificationMessagePart.fromDomain(it) },
            link = notification.link,
            payload = notification.payload,
            deleted = notification.isDeleted,
            deletedAt = ServiceTimeConverter.toInstant(notification.deletedAt),
            createdAt = ServiceTimeConverter.toInstant(notification.createdAt),
        )
    }
}
