package org.example.notification.adapter.out.cache

import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.databind.ObjectMapper
import org.example.common.redis.codec.RedisCodecSupport
import org.example.common.redis.codec.RedisHashCodec
import org.example.notification.domain.model.NotificationMessagePart
import org.example.notification.domain.model.NotificationType
import org.springframework.stereotype.Component

@Component
class RedisNotificationCodec(private val objectMapper: ObjectMapper) : RedisHashCodec<RedisNotification> {

    override fun read(source: Map<String, String>): RedisNotification? {
        if (source.isEmpty()) return null

        return RedisNotification(
            id = RedisCodecSupport.nullable(source["id"]),
            type = RedisCodecSupport.parseEnum(source["type"], NotificationType::class.java),
            title = RedisCodecSupport.nullable(source["title"]),
            message = RedisCodecSupport.nullable(source["message"]),
            messageParts = RedisCodecSupport.fromJson(objectMapper, source["message_parts"], MESSAGE_PARTS, emptyList()),
            link = RedisCodecSupport.nullable(source["link"]),
            payload = RedisCodecSupport.fromJson(objectMapper, source["payload"], PAYLOAD, emptyMap()),
            createdAt = RedisCodecSupport.parseInstant(source["created_at"]),
        )
    }

    override fun write(notification: RedisNotification): Map<String, String> = mapOf(
        "id" to notification.id,
        "type" to notification.type.name,
        "title" to notification.title,
        "message" to notification.message,
        "message_parts" to RedisCodecSupport.toJson(objectMapper, notification.messageParts),
        "link" to RedisCodecSupport.str(notification.link),
        "payload" to RedisCodecSupport.toJson(objectMapper, notification.payload),
        "created_at" to RedisCodecSupport.str(notification.createdAt),
    )

    // 알림 정보는 불변이라 부분 갱신 경로가 없다. 계약 충족용 최소 구현.
    override fun writePartial(updated: Map<String, Any?>): Map<String, String> =
        updated.mapValues { (_, value) -> RedisCodecSupport.str(value) }

    private companion object {
        private val MESSAGE_PARTS = object : TypeReference<List<NotificationMessagePart>>() {}
        private val PAYLOAD = object : TypeReference<Map<String, Any>>() {}
    }
}
