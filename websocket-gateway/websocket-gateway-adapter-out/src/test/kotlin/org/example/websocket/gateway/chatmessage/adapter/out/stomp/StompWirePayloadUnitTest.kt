package org.example.websocket.gateway.chatmessage.adapter.out.stomp

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.SerializationFeature
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule
import org.assertj.core.api.Assertions.assertThat
import org.example.websocket.gateway.chatmessage.adapter.out.stomp.payload.StompChatMessageAckPayload
import org.example.websocket.gateway.chatmessage.adapter.out.stomp.payload.StompChatMessageBatchPayload
import org.example.websocket.gateway.chatmessage.adapter.out.stomp.payload.StompChatMessagePayload
import org.example.websocket.gateway.chatmessage.application.service.command.ChatMessageBroadcastCommand
import org.example.websocket.gateway.chatroom.adapter.out.stomp.payload.StompMyChatRoomBadgePayload
import org.example.websocket.gateway.chatroom.application.service.command.MyChatRoomBadgeCommand
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.Instant

class StompWirePayloadUnitTest {

    private val mapper = ObjectMapper()
        .registerModule(JavaTimeModule())
        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)

    @Test
    @DisplayName("성공·실패 ACK의 JSON 모양을 유지한다")
    fun ack() {
        assertJson(
            StompChatMessageAckPayload.ofSuccess("m", "c", true, 7L),
            """{"id":"m","clientMessageId":"c","success":true,"ts":7,"errors":null,"errorCode":null}""",
        )
        assertJson(
            StompChatMessageAckPayload.ofFailure("c", "INTERNAL"),
            """{"id":null,"clientMessageId":"c","success":false,"ts":0,"errors":null,"errorCode":"INTERNAL"}""",
        )
    }

    @Test
    @DisplayName("채팅 메시지 봉투의 JSON 모양을 유지한다")
    fun batch() {
        val message = StompChatMessagePayload.from(ChatMessageBroadcastCommand("m", "r", "w", "안녕", 7L, null))

        assertJson(
            StompChatMessageBatchPayload("r", listOf(message)),
            """{"roomId":"r","messages":[{"messageId":"m","roomId":"r","writerId":"w","content":"안녕",
                "timestamp":7,"clientMessageId":null}]}""",
        )
    }

    @Test
    @DisplayName("뱃지의 JSON 모양을 유지하고 대상 사용자는 싣지 않는다")
    fun badge() {
        val at = Instant.parse("2026-05-14T04:00:00Z")

        assertJson(
            StompMyChatRoomBadgePayload.from(MyChatRoomBadgeCommand("r", setOf("u"), "안녕", at)),
            """{"roomId":"r","lastMsgContent":"안녕","lastMsgCreatedAt":"2026-05-14T04:00:00Z"}""",
        )
        assertJson(
            StompMyChatRoomBadgePayload.from(MyChatRoomBadgeCommand("r", setOf("u"), null, null)),
            """{"roomId":"r","lastMsgContent":null,"lastMsgCreatedAt":null}""",
        )
    }

    private fun assertJson(payload: Any, expected: String) {
        assertThat(mapper.readTree(mapper.writeValueAsString(payload))).isEqualTo(mapper.readTree(expected))
    }
}
