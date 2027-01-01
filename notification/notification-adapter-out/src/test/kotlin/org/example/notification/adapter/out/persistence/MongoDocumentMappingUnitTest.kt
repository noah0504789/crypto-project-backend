package org.example.notification.adapter.out.persistence

import org.assertj.core.api.Assertions.assertThat
import org.bson.Document
import org.bson.types.ObjectId
import org.example.notification.domain.model.Notification
import org.example.notification.domain.model.NotificationMessagePart
import org.example.notification.domain.model.NotificationRecipient
import org.example.notification.domain.model.NotificationType
import org.example.notification.infra.config.MongoConfig
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.data.mongodb.core.convert.DefaultMongoTypeMapper
import org.springframework.data.mongodb.core.convert.MappingMongoConverter
import org.springframework.data.mongodb.core.convert.NoOpDbRefResolver
import org.springframework.data.mongodb.core.index.MongoPersistentEntityIndexResolver
import org.springframework.data.mongodb.core.mapping.MongoMappingContext
import java.time.Instant
import java.time.LocalDateTime
import java.util.Date
import java.util.UUID

/** 운영 설정(MongoConfig)의 이름 규칙으로 저장 문서 모양과 인덱스를 확인한다. */
class MongoDocumentMappingUnitTest {

    private val conversions = MongoConfig().mongoCustomConversions()
    private val context: MongoMappingContext = MongoConfig().mongoMappingContext(conversions).apply {
        setInitialEntitySet(setOf(MongoNotification::class.java, MongoNotificationRecipient::class.java))
        afterPropertiesSet()
    }
    private val converter = MappingMongoConverter(NoOpDbRefResolver.INSTANCE, context).apply {
        setTypeMapper(DefaultMongoTypeMapper(null))
        setCustomConversions(conversions)
        afterPropertiesSet()
    }

    @Test
    @DisplayName("알림 문서를 snake_case 로 쓰고 같은 알림으로 읽는다")
    fun mapsNotification() {
        val notification = Notification.rehydrate(
            ID, NotificationType.PRICE_ALERT, "제목", "본문", listOf(NotificationMessagePart.bold("본문")),
            null, mapOf<String, Any>("code" to "KRW-BTC"), false, null, AT,
        )
        val document = Document()

        converter.write(MongoNotification.fromDomain(notification), document)

        assertThat(document).isEqualTo(
            Document("_id", ObjectId(ID)).append("type", "PRICE_ALERT").append("title", "제목").append("message", "본문")
                .append("message_parts", listOf(Document("text", "본문").append("bold", true).append("line_break_after", false)))
                .append("payload", Document("code", "KRW-BTC")).append("deleted", false).append("created_at", Date.from(INSTANT)),
        )
        assertThat(converter.read(MongoNotification::class.java, document).toDomain())
            .usingRecursiveComparison().isEqualTo(notification)
    }

    @Test
    @DisplayName("필드가 빠진 옛 알림 문서도 기본값으로 읽는다")
    fun readsNotificationWithMissingFields() {
        val document = Document("_id", ObjectId(ID)).append("type", "PRICE_ALERT").append("title", "제목").append("message", "본문")
            .append("message_parts", listOf(Document("bold", true).append("line_break_after", false)))

        val notification = converter.read(MongoNotification::class.java, document).toDomain()

        assertThat(notification.messageParts).containsExactly(NotificationMessagePart.bold(""))
        assertThat(notification.payload).isEmpty()
        assertThat(notification.isDeleted).isFalse()
        assertThat(notification.createdAt).isNull()
    }

    @Test
    @DisplayName("수신자 문서를 snake_case 로 쓰고 같은 수신자로 읽는다")
    fun mapsRecipient() {
        val recipient = NotificationRecipient.rehydrate("200000000000000000000001", ID, UUID(0, 1), true, AT, AT)
        val document = Document()

        converter.write(MongoNotificationRecipient.fromDomain(recipient), document)

        assertThat(document).isEqualTo(
            Document("_id", ObjectId("200000000000000000000001")).append("notification_id", ObjectId(ID))
                .append("receiver_id", UUID(0, 1)).append("read", true)
                .append("read_at", Date.from(INSTANT)).append("delivered_at", Date.from(INSTANT)),
        )
        assertThat(converter.read(MongoNotificationRecipient::class.java, document).toDomain())
            .usingRecursiveComparison().isEqualTo(recipient)
    }

    @Test
    @DisplayName("read 가 빠진 수신자 문서는 읽지 않은 알림이다")
    fun readsRecipientWithMissingRead() {
        val document = Document("_id", ObjectId()).append("notification_id", ObjectId(ID)).append("receiver_id", UUID(0, 1))

        val recipient = converter.read(MongoNotificationRecipient::class.java, document).toDomain()

        assertThat(recipient.isRead).isFalse()
        assertThat(recipient.readAt).isNull()
        assertThat(recipient.deliveredAt).isNull()
    }

    @Test
    @DisplayName("인덱스 이름, 키, 중복 방지 조건을 유지한다")
    fun keepsIndexes() {
        assertThat(indexes(MongoNotification::class.java)).containsExactlyInAnyOrder(
            """idx_deleted_created {"deleted": 1, "createdAt": -1} unique=false""",
            """idx_type_deleted_created {"type": 1, "deleted": 1, "createdAt": -1} unique=false""",
        )
        assertThat(indexes(MongoNotificationRecipient::class.java)).containsExactlyInAnyOrder(
            """ux_notification_recipient_notification_receiver {"notificationId": 1, "receiverId": 1} unique=true""",
            """idx_receiver_delivered {"receiverId": 1, "deliveredAt": -1} unique=false""",
            """idx_receiver_read_delivered {"receiverId": 1, "read": 1, "deliveredAt": -1} unique=false""",
            """idx_notification {"notificationId": 1} unique=false""",
        )
    }

    private fun indexes(type: Class<*>): List<String> =
        MongoPersistentEntityIndexResolver(context).resolveIndexFor(type).map {
            val options = it.indexOptions
            "${options.getString("name")} ${it.indexKeys.toJson()} unique=${options.getBoolean("unique", false)}"
        }

    private companion object {
        const val ID = "100000000000000000000001"
        val AT: LocalDateTime = LocalDateTime.of(2026, 1, 1, 10, 0)
        val INSTANT: Instant = Instant.parse("2026-01-01T01:00:00Z")
    }
}
