package org.example.notification.adapter.out.cache

import com.fasterxml.jackson.databind.ObjectMapper
import org.assertj.core.api.Assertions.assertThat
import org.example.notification.domain.model.Notification
import org.example.notification.domain.model.NotificationMessagePart
import org.example.notification.domain.model.NotificationType
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

class RedisNotificationCodecUnitTest {

    private val codec = RedisNotificationCodec(ObjectMapper())

    @Test
    @DisplayName("이미 캐시에 있는 값도 읽히도록 hash 필드 이름과 값 형식을 유지한다")
    fun writesHashFields() {
        val notification = Notification.rehydrate(
            "n1", NotificationType.PRICE_ALERT, "제목", "본문", listOf(NotificationMessagePart.bold("본문")),
            null, mapOf<String, Any>("code" to "KRW-BTC"), false, null, CREATED_AT,
        )

        assertThat(codec.write(RedisNotification.fromDomain(notification))).isEqualTo(HASH)
    }

    @Test
    @DisplayName("hash 를 도메인으로 되돌린다")
    fun readsHash() {
        val notification = codec.read(HASH)!!.toDomain()

        assertThat(notification.id).isEqualTo("n1")
        assertThat(notification.type).isEqualTo(NotificationType.PRICE_ALERT)
        assertThat(notification.messageParts).containsExactly(NotificationMessagePart.bold("본문"))
        assertThat(notification.link).isNull()
        assertThat(notification.payload).isEqualTo(mapOf("code" to "KRW-BTC"))
        assertThat(notification.createdAt).isEqualTo(CREATED_AT)
    }

    @Test
    @DisplayName("본문 조각과 payload 가 비어 있으면 빈 값으로 읽고, 빈 hash 는 null 이다")
    fun readsBlankFields() {
        val notification = codec.read(HASH + mapOf("message_parts" to "", "payload" to "", "created_at" to ""))!!.toDomain()

        assertThat(notification.messageParts).isEmpty()
        assertThat(notification.payload).isEmpty()
        assertThat(notification.createdAt).isNull()
        assertThat(codec.read(mapOf())).isNull()
    }

    private companion object {
        val CREATED_AT: LocalDateTime = LocalDateTime.of(2026, 1, 1, 10, 0)
        val HASH = mapOf(
            "id" to "n1",
            "type" to "PRICE_ALERT",
            "title" to "제목",
            "message" to "본문",
            "message_parts" to """[{"text":"본문","bold":true,"lineBreakAfter":false}]""",
            "link" to "",
            "payload" to """{"code":"KRW-BTC"}""",
            "created_at" to "2026-01-01T01:00:00Z",
        )
    }
}
