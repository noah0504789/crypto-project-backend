package org.example.chat

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.SerializationFeature
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule
import org.assertj.core.api.Assertions.assertThat
import org.example.chat.chatmessage.adapter.`in`.grpc.GrpcChatMessageMapper
import org.example.chat.chatmessage.adapter.`in`.web.dto.ChatMessageCursor
import org.example.chat.chatmessage.adapter.`in`.web.dto.ChatMessageResponse
import org.example.chat.chatmessage.application.service.command.ChatMessageSaveCommand
import org.example.chat.chatmessage.application.service.result.ChatMessageSaveResult
import org.example.chat.chatmessage.domain.model.ChatMessage
import org.example.chat.chatroom.adapter.`in`.web.dto.ChatRoomCreateRequest
import org.example.chat.chatroom.adapter.`in`.web.dto.ChatRoomCursor
import org.example.chat.chatroom.adapter.`in`.web.dto.ChatRoomResponse
import org.example.chat.chatroom.adapter.`in`.web.dto.ChatRoomUpdateRequest
import org.example.chat.chatroom.adapter.`in`.web.dto.MyChatRoomCursor
import org.example.chat.chatroom.adapter.`in`.web.dto.MyChatRoomResponse
import org.example.chat.chatroom.application.service.command.ChatRoomCreateCommand
import org.example.chat.chatroom.application.service.command.ChatRoomUpdateCommand
import org.example.chat.chatroom.application.service.result.MyChatRoomSummary
import org.example.chat.chatroom.domain.model.ChatRoom
import org.example.chat.chatroom.domain.model.ChatRoomCategory
import org.example.grpc.chatmessage.GrpcChatMessageRequest
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDateTime

/** 프론트가 읽는 응답 JSON 과 요청 JSON 을 고정한다. */
class ChatWebJsonContractUnitTest {

    private val mapper: ObjectMapper = ObjectMapper().registerModule(JavaTimeModule())
        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
    private val at = Instant.parse("2026-01-01T01:00:00Z")
    private val room = ChatRoom.rehydrateWithLatest(
        "r-1", "u-1", "제목", "설명", ChatRoomCategory.FREE, setOf("u-1"), 3L, 10L, "m-1", "hi", at,
        LocalDateTime.of(2026, 1, 1, 10, 0),
    )

    @Test
    @DisplayName("메시지 응답")
    fun messageResponse() {
        assertJson(
            ChatMessageResponse.fromDomain(ChatMessage.rehydrate("m-1", "r-1", "w-1", "hi", at)),
            """{"id":"m-1","roomId":"r-1","writerId":"w-1","content":"hi","createdAt":"2026-01-01T01:00:00Z"}""",
        )
    }

    @Test
    @DisplayName("방 응답")
    fun roomResponse() {
        assertJson(
            ChatRoomResponse.fromDomain(room),
            """{"id":"r-1","hostId":"u-1","title":"제목","description":"설명","category":"FREE","msgCnt":3,"lastMsgSeq":10,"memberCnt":1,"popularity":3.0,"createdAt":"2026-01-01T01:00:00Z"}""",
        )
    }

    @Test
    @DisplayName("내 방 응답. 최신 메시지가 없으면 시각은 null 로 나간다")
    fun myRoomResponse() {
        val empty = ChatRoom.rehydrateWithLatest(
            "r-1", "u-1", "제목", "설명", ChatRoomCategory.FREE, setOf("u-1"), 0L, null, null, null, null, LocalDateTime.MIN,
        )

        assertJson(
            MyChatRoomResponse.from(MyChatRoomSummary.fromRoom(room, 4L)),
            """{"id":"r-1","hostId":"u-1","title":"제목","description":"설명","category":"FREE","memberCnt":1,"lastMsgContent":"hi","lastMsgCreatedAt":"2026-01-01T01:00:00Z","unreadMsgCnt":6}""",
        )
        assertJson(
            MyChatRoomResponse.from(MyChatRoomSummary.fromRoom(empty, 4L)),
            """{"id":"r-1","hostId":"u-1","title":"제목","description":"설명","category":"FREE","memberCnt":1,"lastMsgContent":"","lastMsgCreatedAt":null,"unreadMsgCnt":0}""",
        )
    }

    @Test
    @DisplayName("방 생성·수정 요청을 읽어 명령으로 바꾼다")
    fun readsRequests() {
        val create = mapper.readValue(
            """{"title":"제목","description":"설명","category":"STUDY"}""", ChatRoomCreateRequest::class.java,
        )
        val update = mapper.readValue("""{"title":"새 제목"}""", ChatRoomUpdateRequest::class.java)

        assertThat(create.toCommand("u-1")).isEqualTo(ChatRoomCreateCommand("u-1", "제목", "설명", ChatRoomCategory.STUDY))
        assertThat(update.isEmpty()).isFalse()
        assertThat(update.toCommand("r-1", "u-1")).isEqualTo(ChatRoomUpdateCommand("r-1", "u-1", "새 제목", null, null))
        assertThat(mapper.readValue("{}", ChatRoomUpdateRequest::class.java).isEmpty()).isTrue()
    }

    @Test
    @DisplayName("커서는 메시지·방은 모든 값이, 내 방은 하나라도 비면 첫 페이지다")
    fun cursors() {
        assertThat(ChatMessageCursor(null, null).isNull()).isTrue()
        assertThat(ChatMessageCursor(null, 1L).isNull()).isFalse()
        assertThat(ChatRoomCursor(null, null).isNull()).isTrue()
        assertThat(ChatRoomCursor("r-1", null).isNull()).isFalse()
        assertThat(MyChatRoomCursor("r-1", true, 1L).isNull()).isFalse()
        assertThat(MyChatRoomCursor(" ", true, 1L).isNull()).isTrue()
        assertThat(MyChatRoomCursor("r-1", null, 1L).isNull()).isTrue()
        assertThat(MyChatRoomCursor("r-1", true, null).isNull()).isTrue()
    }

    @Test
    @DisplayName("gRPC 저장 요청과 응답의 모든 값을 옮긴다")
    fun mapsGrpcSave() {
        val request = GrpcChatMessageRequest.newBuilder().setMessageId("m-1").setRoomId("r-1").setWriterId("w-1")
            .setContent("hi").setClientMessageId("c-1").build()

        assertThat(GrpcChatMessageMapper().toSaveCommand(request))
            .isEqualTo(ChatMessageSaveCommand("m-1", "r-1", "w-1", "hi", "c-1"))
        with(GrpcChatMessageMapper().toSaveResponse(ChatMessageSaveResult("m-1", 5L))) {
            assertThat(success).isTrue()
            assertThat(id).isEqualTo("m-1")
            assertThat(ts).isEqualTo(5L)
        }
    }

    private fun assertJson(value: Any, json: String) {
        assertThat(mapper.writeValueAsString(value)).isEqualTo(json)
    }
}
