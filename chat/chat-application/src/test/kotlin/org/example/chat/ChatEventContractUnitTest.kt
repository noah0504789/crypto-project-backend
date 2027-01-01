package org.example.chat

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.SerializationFeature
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule
import org.assertj.core.api.Assertions.assertThat
import org.example.chat.chatmessage.application.event.ChatMessageEventList
import org.example.chat.chatmessage.application.event.ChatMessagePersistEvent
import org.example.chat.chatmessage.application.event.dlq.ChatMessageCacheRefillDlqEvent
import org.example.chat.chatmessage.application.event.dlq.ChatMessageDlqEventList
import org.example.chat.chatmessage.application.event.dlq.ChatMessagePersistDlqEvent
import org.example.chat.chatroom.application.event.ChatRoomActiveEvent
import org.example.chat.chatroom.application.event.ChatRoomCacheDeleteEvent
import org.example.chat.chatroom.application.event.ChatRoomEventList
import org.example.chat.chatroom.application.event.ChatRoomInfoCacheInvalidateEvent
import org.example.chat.chatroom.application.event.ChatRoomMemberActivityCacheInvalidateEvent
import org.example.chat.chatroom.application.event.dlq.ChatRoomActiveDlqEvent
import org.example.chat.chatroom.application.event.dlq.ChatRoomCacheDeleteDlqEvent
import org.example.chat.chatroom.application.event.dlq.ChatRoomInfoCacheInvalidateDlqEvent
import org.example.chat.chatroom.application.event.dlq.ChatRoomMemberActivityCacheInvalidateDlqEvent
import org.example.chat.chatroom.domain.model.ChatRoomCategory
import org.example.common.dlq.domain.event.AbstractDlqEvent
import org.example.common.outbox.domain.OutboxDispatchType
import org.example.common.outbox.domain.OutboxDomainType
import org.example.common.outbox.domain.event.AbstractOutboxEvent
import org.example.contract.chatmessage.ChatMessagePayload
import org.example.contract.chatroom.MyChatRoomBadgePayload
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.Instant

/** Outbox·DLQ 에 저장돼 Kafka 로 나가는 JSON 과 topic·key 를 고정한다. */
class ChatEventContractUnitTest {

    private val mapper: ObjectMapper = ObjectMapper().registerModule(JavaTimeModule())
        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
    private val payload = ChatMessagePayload("m-1", "r-1", "w-1", "hi", Instant.parse("2026-01-01T01:00:00Z"))

    @Test
    @DisplayName("메시지 저장은 저장·전달·뱃지 이벤트 세 건을 정해진 topic 과 key 로 낸다")
    fun savedMessageEvents() {
        val badge = MyChatRoomBadgePayload.ofLastMessage("r-1", setOf("w-1"), "hi", payload.createdAt)

        val events = ChatMessageEventList.forSavedMessage(payload, badge, null).eventList

        assertThat(events.map { route(it) }).containsExactly(
            "chat.message.persist.v1 chatmessage-event m-1 r-1 GENERAL",
            "chat.message.broadcast.v1 chatmessage-broadcast-event m-1 r-1 BROADCAST",
            "chat.room.badge.broadcast.v1 chatroom-broadcast-event r-1 r-1 BROADCAST",
        )
        assertJson(events[0], """{"payload":$PAYLOAD}""")
        assertJson(events[1], """{"payload":$PAYLOAD,"clientMessageId":null}""")
        assertThat(mapper.readValue(mapper.writeValueAsString(events[0]), ChatMessagePersistEvent::class.java))
            .isEqualTo(ChatMessagePersistEvent(payload))
    }

    @Test
    @DisplayName("캐시 채우기 이벤트는 BROADCAST 주기로 나가고 메시지 내용을 담는다")
    fun refillEvent() {
        val event = ChatMessageEventList.forCacheRefill(payload).eventList.single()

        assertThat(route(event)).isEqualTo("chat.message.cache.refill.v1 chatmessage-cache-event m-1 r-1 BROADCAST")
        assertJson(event, """{"payload":$PAYLOAD}""")
    }

    @Test
    @DisplayName("방 이벤트의 JSON 과 topic·key 를 유지하고 그대로 다시 읽는다")
    fun roomEvents() {
        val active = ChatRoomActiveEvent("r-1", "u-1", 3L, 4L)
        val invalidate = ChatRoomInfoCacheInvalidateEvent("r-1", setOf(ChatRoomCategory.FREE))
        val activity = ChatRoomMemberActivityCacheInvalidateEvent("r-1", "u-1")

        assertThat(ChatRoomEventList.of(active, invalidate, activity).eventList.map { route(it) }).containsExactly(
            "chat.room.active.v1 chatroom-event r-1 r-1 GENERAL",
            "chat.room.info-cache.invalidate.v1 chatroom-event r-1 r-1 GENERAL",
            "chat.room.member-activity-cache.invalidate.v1 chatroom-event r-1 r-1 GENERAL",
        )
        assertRoundTrip(active, """{"id":"r-1","memberId":"u-1","lastMsgSeq":3,"lastMsgMs":4}""")
        assertRoundTrip(invalidate, """{"id":"r-1","categories":["FREE"]}""")
        assertRoundTrip(activity, """{"id":"r-1","memberId":"u-1"}""")
        assertThat(read("""{"id":"r-1"}""", ChatRoomInfoCacheInvalidateEvent::class.java).categories).isEmpty()
    }

    @Test
    @DisplayName("방 캐시 삭제 이벤트는 멤버 목록을 memberids 로 쓰고, 읽을 때는 memberIds 도 받는다")
    fun cacheDeleteEventNames() {
        val event = ChatRoomCacheDeleteEvent("r-1", ChatRoomCategory.STUDY, "제목", setOf("u-1"))
        val json = """{"id":"r-1","category":"STUDY","title":"제목","memberids":["u-1"]}"""

        assertThat(route(event)).isEqualTo("chat.room.cache.delete.v1 chatroom-event r-1 r-1 GENERAL")
        assertRoundTrip(event, json)
        assertThat(read(json.replace("memberids", "memberIds"), ChatRoomCacheDeleteEvent::class.java).memberids)
            .containsExactly("u-1")
    }

    @Test
    @DisplayName("DLQ 이벤트는 오류 내용까지 JSON 에 담고 그대로 다시 읽는다")
    fun dlqEvents() {
        val events = listOf(
            ChatMessagePersistDlqEvent(payload, "boom"),
            ChatMessageCacheRefillDlqEvent(payload, "boom"),
            ChatRoomActiveDlqEvent("r-1", "u-1", 3L, 4L, "boom"),
            ChatRoomCacheDeleteDlqEvent("r-1", ChatRoomCategory.STUDY, "제목", setOf("u-1"), "boom"),
            ChatRoomInfoCacheInvalidateDlqEvent("r-1", setOf(ChatRoomCategory.FREE), "boom"),
            ChatRoomMemberActivityCacheInvalidateDlqEvent("r-1", "u-1", "boom"),
        )

        assertThat(ChatMessageDlqEventList.of(*events.toTypedArray()).eventList.map { route(it) }).containsExactly(
            "chat.message.persist.dlq.v1 chatmessage-event.dlq m-1 m-1 CHAT boom",
            "chat.message.cache.refill.dlq.v1 chatmessage-event.dlq m-1 m-1 CHAT boom",
            "chat.room.active.dlq.v1 chatroom-event.dlq r-1 r-1 CHAT boom",
            "chat.room.cache.delete.dlq.v1 chatroom-event.dlq r-1 r-1 CHAT boom",
            "chat.room.info-cache.invalidate.dlq.v1 chatroom-event.dlq r-1 r-1 CHAT boom",
            "chat.room.member-activity-cache.invalidate.dlq.v1 chatroom-event.dlq r-1 r-1 CHAT boom",
        )
        assertRoundTrip(events[0], """{"payload":$PAYLOAD,"errorMessage":"boom"}""")
        assertRoundTrip(events[1], """{"payload":$PAYLOAD,"errorMessage":"boom"}""")
        assertRoundTrip(events[2], """{"id":"r-1","memberId":"u-1","lastMsgSeq":3,"lastMsgMs":4,"errorMessage":"boom"}""")
        assertRoundTrip(events[3], """{"id":"r-1","category":"STUDY","title":"제목","memberIds":["u-1"],"errorMessage":"boom"}""")
        assertRoundTrip(events[4], """{"id":"r-1","categories":["FREE"],"errorMessage":"boom"}""")
        assertRoundTrip(events[5], """{"id":"r-1","memberId":"u-1","errorMessage":"boom"}""")
    }

    private fun route(event: AbstractOutboxEvent): String {
        assertThat(event.domainType).isEqualTo(OutboxDomainType.CHAT)
        val dispatch: OutboxDispatchType = event.dispatchType
        return "${event.messageType} ${event.aggregateType} ${event.aggregateId} ${event.partitionKey} $dispatch"
    }

    private fun route(event: AbstractDlqEvent): String =
        "${event.messageType} ${event.aggregateType} ${event.sourceId} ${event.aggregateId} ${event.domainType} ${event.errorMessage}"

    private fun assertRoundTrip(event: Any, json: String) {
        assertJson(event, json)
        assertThat(read(json, event.javaClass).toString()).isEqualTo(event.toString())
    }

    private fun assertJson(event: Any, json: String) {
        assertThat(mapper.writeValueAsString(event)).isEqualTo(json)
    }

    private fun <T> read(json: String, type: Class<T>): T = mapper.readValue(json, type)

    private companion object {
        const val PAYLOAD =
            """{"id":"m-1","roomId":"r-1","writerId":"w-1","content":"hi","createdAt":"2026-01-01T01:00:00Z"}"""
    }
}
