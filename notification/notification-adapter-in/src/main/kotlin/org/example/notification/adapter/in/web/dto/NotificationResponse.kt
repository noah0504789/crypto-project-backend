package org.example.notification.adapter.`in`.web.dto

import org.example.common.time.ServiceTimeConverter
import org.example.notification.application.service.result.NotificationInboxItem

data class NotificationResponse(
    val id: String,
    val recipientId: String,
    val title: String,
    val message: String,
    val messageParts: List<NotificationMessagePartResponse>,
    val read: Boolean,
    val readAt: String?,
    val deliveredAt: String?,
    val deliveredAtMs: Long?,
    val createdAt: String?,
    val link: String?,
) {

    companion object {

        fun from(item: NotificationInboxItem): NotificationResponse = NotificationResponse(
            id = item.notificationId,
            recipientId = item.recipientId,
            title = item.title,
            message = item.message,
            messageParts = item.messageParts.map { NotificationMessagePartResponse.from(it) },
            read = item.read,
            readAt = item.readAt?.toString(),
            deliveredAt = item.deliveredAt?.toString(),
            // 커서 페이지네이션 계약: 다음 페이지 요청의 lastDeliveredAtMs로 그대로 되돌려 보낸다.
            // 저장 시 동일 서비스 존 기준 Instant가 되므로 ServiceTimeConverter로 정확히 복원된다(null은 null 유지).
            deliveredAtMs = ServiceTimeConverter.toInstant(item.deliveredAt)?.toEpochMilli(),
            createdAt = item.createdAt?.toString(),
            link = item.link,
        )
    }
}
