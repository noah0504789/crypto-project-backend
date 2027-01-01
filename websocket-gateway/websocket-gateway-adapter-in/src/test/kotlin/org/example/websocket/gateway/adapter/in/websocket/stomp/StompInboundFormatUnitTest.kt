package org.example.websocket.gateway.adapter.`in`.websocket.stomp

import com.fasterxml.jackson.databind.ObjectMapper
import jakarta.validation.Validation
import org.assertj.core.api.Assertions.assertThat
import org.example.websocket.gateway.adapter.`in`.websocket.stomp.dto.StompChatMessageAckResponse
import org.example.websocket.gateway.adapter.`in`.websocket.stomp.dto.StompChatMessageSendRequest
import org.example.websocket.gateway.adapter.`in`.websocket.stomp.exception.StompChatMessageExceptionHandler
import org.example.websocket.gateway.adapter.`in`.websocket.stomp.ratelimit.ChatMessageRateLimitExceededException
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.springframework.messaging.Message
import org.springframework.messaging.handler.annotation.MessageExceptionHandler
import org.springframework.messaging.handler.annotation.MessageMapping
import org.springframework.messaging.handler.annotation.support.MethodArgumentNotValidException
import org.springframework.messaging.simp.annotation.SendToUser
import org.springframework.messaging.support.MessageBuilder

class StompInboundFormatUnitTest {

    private val mapper = ObjectMapper()
    private val handler = StompChatMessageExceptionHandler(mapper)

    @Test
    @DisplayName("전송 요청 JSON을 읽고 빈 값과 1000자 초과를 걸러낸다")
    fun sendRequest() {
        val valid = read("""{"clientMessageId":"c","roomId":"r","writerId":"w","content":"안녕"}""")

        assertThat(valid).isEqualTo(StompChatMessageSendRequest("c", "r", "w", "안녕"))
        assertThat(violations(valid)).isEmpty()
        assertThat(violations(read("{}"))).containsExactlyInAnyOrder("clientMessageId", "roomId", "writerId", "content")
        assertThat(violations(StompChatMessageSendRequest("c", "r", "w", "가".repeat(1000)))).isEmpty()
        assertThat(violations(StompChatMessageSendRequest("c", "r", "w", "가".repeat(1001)))).containsExactly("content")
    }

    @Test
    @DisplayName("실패 ACK의 JSON 모양을 유지한다")
    fun ackResponse() {
        assertThat(mapper.readTree(mapper.writeValueAsString(StompChatMessageAckResponse.ofFailure("c", "X")))).isEqualTo(
            mapper.readTree(
                """{"id":null,"clientMessageId":"c","success":false,"ts":0,"errors":null,"errorCode":"X"}""",
            ),
        )
    }

    @Test
    @DisplayName("실패 종류마다 정해진 코드로 답하고, 메시지가 없거나 글자여도 답한다")
    fun errorCodes() {
        val text: Message<*> = MessageBuilder.withPayload("""{"clientMessageId":"c"}""").build()
        val invalid = mock(MethodArgumentNotValidException::class.java)

        assertThat(handler.handleRateLimitExceeded(ChatMessageRateLimitExceededException("c")))
            .isEqualTo(StompChatMessageAckResponse.ofFailure("c", "RATE_LIMIT_EXCEEDED"))
        assertThat(handler.handleValidationException(invalid, text))
            .isEqualTo(StompChatMessageAckResponse.ofFailure("c", "VALIDATION_ERROR"))
        assertThat(handler.handleException(Exception("x"), null))
            .isEqualTo(StompChatMessageAckResponse.ofFailure(null, "SERVER_ERROR"))
        assertThat(handler.handleException(Exception("x"), MessageBuilder.withPayload(1).build()))
            .isEqualTo(StompChatMessageAckResponse.ofFailure(null, "SERVER_ERROR"))
    }

    @Test
    @DisplayName("수신 경로와 실패 ACK 목적지를 유지한다")
    fun destinations() {
        val mapping = StompController::class.java.methods.single { it.isAnnotationPresent(MessageMapping::class.java) }
        val handlers = StompChatMessageExceptionHandler::class.java.methods
            .filter { it.isAnnotationPresent(MessageExceptionHandler::class.java) }

        assertThat(mapping.getAnnotation(MessageMapping::class.java).value).containsExactly("/chat.send")
        assertThat(handlers).hasSize(4).allSatisfy {
            assertThat(it.getAnnotation(SendToUser::class.java).value).containsExactly("/queue/chat/ack")
        }
    }

    private fun read(json: String) = mapper.readValue(json, StompChatMessageSendRequest::class.java)

    private fun violations(request: StompChatMessageSendRequest): List<String> =
        Validation.buildDefaultValidatorFactory().use { factory ->
            factory.validator.validate(request).map { it.propertyPath.toString() }
        }
}
