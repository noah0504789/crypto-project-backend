package org.example.notification.adapter.out.cache

import org.example.common.time.ServiceTimeConverter
import org.example.notification.domain.model.Notification
import org.example.notification.domain.model.NotificationMessagePart
import org.example.notification.domain.model.NotificationType
import java.time.Instant

/**
 * Notification 캐시 표현. 조회에 필요한 불변 알림 정보만 담는다.
 * recipient(읽음 상태)는 캐싱 대상이 아니다.
 */
data class RedisNotification(
    val id: String,
    val type: NotificationType,
    val title: String,
    val message: String,
    val messageParts: List<NotificationMessagePart>,
    val link: String?,
    val payload: Map<String, Any>,
    val createdAt: Instant?,
) {

    /**
     * 캐시에는 삭제되지 않은 알림만 적재하므로 deleted=false 로 rehydrate 한다.
     */
    fun toDomain(): Notification = Notification.rehydrate(
        id,
        type,
        title,
        message,
        messageParts,
        link,
        payload,
        false,
        null,
        ServiceTimeConverter.toLocalDateTime(createdAt),
    )

    companion object {

        fun fromDomain(domain: Notification): RedisNotification = RedisNotification(
            domain.id,
            domain.type,
            domain.title,
            domain.message,
            domain.messageParts,
            domain.link,
            domain.payload,
            ServiceTimeConverter.toInstant(domain.createdAt),
        )
    }
}
