package org.example.notification.adapter.out.cache

import org.example.common.enums.RedisKey.NOTIFICATION_INFO
import org.example.common.redis.codec.RedisHashCodec
import org.example.common.redis.failover.CacheFailOpen
import org.example.common.redis.operation.StringRedisHashOperations
import org.example.notification.application.port.out.NotificationCachePort
import org.example.notification.domain.model.Notification
import org.example.notification.exception.NotificationCacheException
import org.example.notification.infra.properties.NotificationCacheProperties
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.data.redis.core.RedisTemplate
import org.springframework.data.redis.core.script.RedisScript
import org.springframework.stereotype.Repository

/**
 * Notification 정보의 Redis 1차 캐시 어댑터.
 *
 * 알림 정보는 **불변**이라 stale 이 없다 → PER·SWR·락 없이 **선적재 + 긴 TTL**로만 운영한다.
 * 콜드 항목은 Redis **LFU 축출**(서버 `maxmemory-policy`, 인프라 설정)로 자동 교체된다.
 * 인덱스는 캐싱하지 않고 알림 정보(id→hash) 만 캐싱한다. 조회 경로는 `@CacheFailOpen` 으로 fail-open.
 */
@Repository
class RedisNotificationAdapter(
    @Qualifier("masterHashRedisTemplate") private val masterHashRedisTemplate: RedisTemplate<String, String>,
    private val hash: StringRedisHashOperations,
    @Qualifier("redisNotificationCodec") private val codec: RedisHashCodec<RedisNotification>,
    @Qualifier("warmUpNotification_lua") private val warmUpNotificationLua: RedisScript<Boolean>,
    @Qualifier("invalidateNotification_lua") private val invalidateNotificationLua: RedisScript<Boolean>,
    notificationCacheProperties: NotificationCacheProperties,
) : NotificationCachePort {

    // 불변 데이터라 TTL 은 "만료 방어"가 아니라 콜드 항목 상한(안전망) 역할. 실제 교체는 LFU 축출이 담당.
    private val cacheTtlSeconds = notificationCacheProperties.ttlSeconds()

    @CacheFailOpen
    override fun findByIds(ids: Set<String>): Map<String, Notification> = buildMap {
        for (id in ids) {
            codec.read(hash.find(NOTIFICATION_INFO.keyFor(id)))?.let { put(id, it.toDomain()) }
        }
    }

    override fun warmUpAll(notifications: List<Notification>) {
        notifications.forEach { warmUp(it) }
    }

    override fun invalidate(id: String) {
        if (id.isBlank()) return

        val infoKey = NOTIFICATION_INFO.keyFor(id)
        if (!masterHashRedisTemplate.execute(invalidateNotificationLua, listOf(infoKey), id)) {
            throw NotificationCacheException("[redis] notification invalidate() failed!")
        }
    }

    private fun warmUp(notification: Notification) {
        val infoKey = NOTIFICATION_INFO.keyFor(notification.id)
        val fields = codec.write(RedisNotification.fromDomain(notification))
        val args = buildList {
            add(fields.size.toString())
            fields.forEach { (field, value) ->
                add(field)
                add(value)
            }
            add(cacheTtlSeconds)
        }

        if (!masterHashRedisTemplate.execute(warmUpNotificationLua, listOf(infoKey), *args.toTypedArray())) {
            throw NotificationCacheException("[redis] notification warmUp() failed! id=${notification.id}")
        }
    }
}
