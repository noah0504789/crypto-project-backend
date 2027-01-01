package org.example.websocket.gateway.adapter.`in`.websocket.stomp.exception

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import org.example.websocket.gateway.adapter.`in`.websocket.stomp.dto.StompChatMessageAckResponse
import org.example.websocket.gateway.adapter.`in`.websocket.stomp.dto.StompChatMessageSendRequest
import org.example.websocket.gateway.adapter.`in`.websocket.stomp.ratelimit.ChatMessageRateLimitExceededException
import org.slf4j.LoggerFactory
import org.springframework.messaging.Message
import org.springframework.messaging.handler.annotation.MessageExceptionHandler
import org.springframework.messaging.handler.annotation.support.MethodArgumentNotValidException
import org.springframework.messaging.simp.annotation.SendToUser
import org.springframework.web.bind.annotation.ControllerAdvice
import org.springframework.web.method.annotation.HandlerMethodValidationException

@ControllerAdvice
class StompChatMessageExceptionHandler(private val objectMapper: ObjectMapper) {

    private val log = LoggerFactory.getLogger(javaClass)

    @MessageExceptionHandler(ChatMessageRateLimitExceededException::class)
    @SendToUser("/queue/chat/ack")
    fun handleRateLimitExceeded(e: ChatMessageRateLimitExceededException): StompChatMessageAckResponse {
        log.warn("[stomp-rate-limit] chat message rejected")
        return StompChatMessageAckResponse.ofFailure(e.clientMessageId, "RATE_LIMIT_EXCEEDED")
    }

    @MessageExceptionHandler(MethodArgumentNotValidException::class)
    @SendToUser("/queue/chat/ack")
    fun handleValidationException(
        e: MethodArgumentNotValidException,
        message: Message<*>?,
    ): StompChatMessageAckResponse {
        log.warn("[stomp] validation error occurred: {}", e.message)
        return StompChatMessageAckResponse.ofFailure(clientMessageIdOf(message), "VALIDATION_ERROR")
    }

    @MessageExceptionHandler(HandlerMethodValidationException::class)
    @SendToUser("/queue/chat/ack")
    fun handleHandlerMethodValidationException(
        e: HandlerMethodValidationException,
        message: Message<*>?,
    ): StompChatMessageAckResponse {
        log.warn("[stomp] handler method validation error occurred: {}", e.message)
        return StompChatMessageAckResponse.ofFailure(clientMessageIdOf(message), "VALIDATION_ERROR")
    }

    @MessageExceptionHandler(Exception::class)
    @SendToUser("/queue/chat/ack")
    fun handleException(e: Exception, message: Message<*>?): StompChatMessageAckResponse {
        log.error("[stomp] unexpected error occurred: {}", e.message, e)
        return StompChatMessageAckResponse.ofFailure(clientMessageIdOf(message), "SERVER_ERROR")
    }

    // 실패 ACK 에 어느 메시지인지가 없으면 발신자는 재전송할 대상을 고르지 못한다.
    // 변환 전 원문(byte[])일 수 있으므로 느슨하게 읽고, 못 읽으면 null 로 둔다.
    private fun clientMessageIdOf(message: Message<*>?): String? =
        try {
            when (val payload = message?.payload) {
                is StompChatMessageSendRequest -> payload.clientMessageId
                is ByteArray -> objectMapper.readTree(payload).clientMessageId()
                is String -> objectMapper.readTree(payload).clientMessageId()
                else -> null
            }
        } catch (ignored: Exception) {
            null
        }

    private fun JsonNode.clientMessageId(): String? =
        if (hasNonNull(CLIENT_MESSAGE_ID)) get(CLIENT_MESSAGE_ID).asText() else null

    private companion object {
        const val CLIENT_MESSAGE_ID = "clientMessageId"
    }
}
