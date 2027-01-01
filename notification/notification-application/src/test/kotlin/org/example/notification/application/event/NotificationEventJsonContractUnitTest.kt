package org.example.notification.application.event

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.json.JsonMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import org.assertj.core.api.Assertions.assertThat
import org.example.notification.application.event.dlq.NotificationSaveDlqEvent
import org.example.notification.application.event.payload.NotificationPayload
import org.example.notification.application.event.payload.NotificationRecipientPayload
import org.example.notification.domain.model.Notification
import org.example.notification.domain.model.NotificationMessagePart
import org.example.notification.domain.model.NotificationType
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.LocalDateTime
import java.util.UUID

/** 저장·DLQ 이벤트는 Outbox 와 Kafka 에 JSON 으로 남으므로 필드 이름과 날짜 형식이 바뀌면 안 된다. */
class NotificationEventJsonContractUnitTest {

    private val objectMapper: ObjectMapper = JsonMapper.builder().findAndAddModules().build()

    @Test
    @DisplayName("저장 이벤트 JSON 은 payload, recipients, chunkIndex 만 담고 날짜 형식을 지킨다")
    fun writesSaveEvent() {
        val actual = objectMapper.readTree(objectMapper.writeValueAsString(saveEvent()))

        assertThat(actual).isEqualTo(objectMapper.readTree(SAVE_EVENT_JSON))
    }

    @Test
    @DisplayName("DLQ 이벤트 JSON 은 저장 이벤트와 같은 모양에 오류 문구를 더한다")
    fun writesDlqEvent() {
        val event = NotificationSaveDlqEvent.from(saveEvent(), "mongo down")

        val actual = objectMapper.readTree(objectMapper.writeValueAsString(event))

        val expected = (objectMapper.readTree(SAVE_EVENT_JSON) as ObjectNode).put("errorMessage", "mongo down")
        assertThat(actual).isEqualTo(expected)
    }

    @Test
    @DisplayName("DLQ 이벤트를 다시 읽어 같은 저장 이벤트로 되돌린다")
    fun restoresSaveEventFromDlq() {
        val restored = objectMapper.readValue(SAVE_EVENT_JSON, NotificationSaveDlqEvent::class.java).toSaveEvent()

        assertThat(restored.payload).isEqualTo(saveEvent().payload)
        assertThat(restored.recipients).isEqualTo(saveEvent().recipients)
        assertThat(restored.partitionKey).isEqualTo("notification-1:2")
    }

    @Test
    @DisplayName("비어서 생략된 목록과 payload 는 빈 값으로 읽는다")
    fun readsOmittedCollectionsAsEmpty() {
        val json = """{"payload":{"id":"notification-1","type":"PRICE_ALERT","title":"제목","message":"본문",
            "deleted":false,"createdAt":"2026/01/01 10:00:00.000"},"chunkIndex":1}"""

        val event = objectMapper.readValue(json, NotificationSaveEvent::class.java)
        val notification = event.payload.toDomain()

        assertThat(event.recipients).isEmpty()
        assertThat(event.toRecipients()).isEmpty()
        assertThat(notification.messageParts).isEmpty()
        assertThat(notification.payload).isEmpty()
        assertThat(notification.link).isNull()
        assertThat(notification.createdAt).isEqualTo(CREATED_AT)
    }

    private fun saveEvent(): NotificationSaveEvent {
        val notification = Notification.rehydrate(
            "notification-1", NotificationType.PRICE_ALERT, "제목", "본문", listOf(NotificationMessagePart.bold("본문")),
            null, mapOf<String, Any>("code" to "KRW-BTC"), false, null, CREATED_AT,
        )
        val recipient = NotificationRecipientPayload.of("recipient-1", "notification-1", UUID(0, 1), CREATED_AT)

        return NotificationSaveEvent.from(NotificationPayload.from(notification), listOf(recipient), 2)
    }

    private companion object {
        val CREATED_AT: LocalDateTime = LocalDateTime.of(2026, 1, 1, 10, 0)
        const val SAVE_EVENT_JSON = """{
            "payload": {
                "id": "notification-1", "type": "PRICE_ALERT", "title": "제목", "message": "본문",
                "messageParts": [{"text": "본문", "bold": true, "lineBreakAfter": false}],
                "link": null, "payload": {"code": "KRW-BTC"}, "deleted": false, "deletedAt": null,
                "createdAt": "2026/01/01 10:00:00.000"
            },
            "recipients": [{
                "id": "recipient-1", "notificationId": "notification-1",
                "receiverId": "00000000-0000-0000-0000-000000000001",
                "read": false, "readAt": null, "deliveredAt": "2026/01/01 10:00:00.000"
            }],
            "chunkIndex": 2
        }"""
    }
}
