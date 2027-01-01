package org.example.notification.application.service

import org.example.notification.application.port.`in`.NotificationQueryUseCase
import org.example.notification.application.port.out.NotificationCachePort
import org.example.notification.application.port.out.NotificationPersistencePort
import org.example.notification.application.service.query.ListNotificationInboxItemsQuery
import org.example.notification.application.service.result.NotificationInboxItem
import org.example.notification.domain.model.Notification
import org.example.notification.domain.model.NotificationRecipient
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

/**
 * inbox 조회 = "정렬/커서(인덱스)"(Mongo recipient) + "알림 정보"(Redis 1차 캐시) 조합.
 *
 * 알림 정보는 불변이라 캐시 hit 은 항상 정답이다. 캐시에 없는 id 만 Mongo 에서 재조회하고 warm-up 한다.
 * cache stampede 는 별도 장치(PER/락) 없이 **생성 시 선적재 + 긴 TTL + LFU 축출**로 완화한다
 * (miss 자체가 드물고, 겹쳐도 싼 포인트 조회 + fail-open 이라 무해).
 */
@Service
class NotificationQueryService(
    private val cache: NotificationCachePort,
    private val persistence: NotificationPersistencePort,
) : NotificationQueryUseCase {

    override fun listInboxItems(query: ListNotificationInboxItemsQuery): List<NotificationInboxItem> {
        val recipients = loadRecipients(query)
        if (recipients.isEmpty()) return emptyList()

        val notifications = resolveNotifications(recipients.map { it.notificationId }.toSet())

        return recipients.mapNotNull { recipient ->
            notifications[recipient.notificationId]?.let { NotificationInboxItem.of(it, recipient) }
        }
    }

    private fun loadRecipients(query: ListNotificationInboxItemsQuery): List<NotificationRecipient> =
        if (query.hasNoCursor()) {
            persistence.listLatestRecipients(query.receiverId, query.limit)
        } else {
            persistence.listRecipientsBefore(
                query.receiverId,
                query.lastRecipientId,
                query.cursorDeliveredAtMs(),
                query.limit,
            )
        }

    /**
     * 캐시 우선으로 알림 정보를 해석한다. hit 은 그대로 쓰고(불변), 없는 id 만 DB 에서 재조회 후 warm-up 한다.
     */
    private fun resolveNotifications(notificationIds: Set<String>): Map<String, Notification> {
        val cached = cache.findByIds(notificationIds)
        val misses = notificationIds - cached.keys
        if (misses.isEmpty()) return cached

        val reloaded = persistence.findByIds(misses)
        warmUpSafely(reloaded)

        return cached + reloaded.associateBy { it.id }
    }

    private fun warmUpSafely(reloaded: List<Notification>) {
        if (reloaded.isEmpty()) return

        try {
            cache.warmUpAll(reloaded)
        } catch (e: RuntimeException) {
            log.warn("[cache] notification warmUp failed. size={}", reloaded.size, e)
        }
    }

    private companion object {
        private val log = LoggerFactory.getLogger(NotificationQueryService::class.java)
    }
}
