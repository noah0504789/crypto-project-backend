package org.example.notification.application.event.payload

import com.fasterxml.jackson.annotation.JsonFormat
import org.example.notification.domain.model.Notification
import org.example.notification.domain.model.NotificationMessagePart
import org.example.notification.domain.model.NotificationType
import java.time.LocalDateTime

// 빈 목록과 빈 payload 는 JSON 에서 생략되어 null 로 읽힐 수 있다.
@JvmRecord
data class NotificationPayload(
    val id: String,
    val type: String,
    val title: String,
    val message: String,
    val messageParts: List<NotificationMessagePart>?,
    val link: String?,
    val payload: Map<String, Any>?,
    val deleted: Boolean,
    @field:JsonFormat(pattern = "yyyy/MM/dd HH:mm:ss.SSS")
    val deletedAt: LocalDateTime?,
    @field:JsonFormat(pattern = "yyyy/MM/dd HH:mm:ss.SSS")
    val createdAt: LocalDateTime?,
) {

    fun toDomain(): Notification = Notification.rehydrate(
        id,
        NotificationType.valueOf(type),
        title,
        message,
        messageParts,
        link,
        payload,
        deleted,
        deletedAt,
        createdAt,
    )

    companion object {

        @JvmStatic
        fun from(notification: Notification): NotificationPayload = NotificationPayload(
            notification.id,
            notification.type.name,
            notification.title,
            notification.message,
            notification.messageParts,
            notification.link,
            notification.payload,
            notification.isDeleted,
            notification.deletedAt,
            notification.createdAt,
        )
    }
}
