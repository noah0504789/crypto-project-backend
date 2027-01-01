package org.example.websocket.gateway.adapter.`in`.websocket.stomp

import jakarta.validation.Valid
import org.example.websocket.gateway.adapter.`in`.websocket.stomp.dto.StompChatMessageSendRequest
import org.example.websocket.gateway.adapter.`in`.websocket.stomp.ratelimit.ChatMessageRateLimitExceededException
import org.example.websocket.gateway.adapter.`in`.websocket.stomp.ratelimit.RedisChatMessageRateLimiter
import org.example.websocket.gateway.chatmessage.application.port.`in`.ChatMessageSendUseCase
import org.example.websocket.gateway.chatmessage.application.service.command.ChatMessageSendCommand
import org.springframework.messaging.handler.annotation.MessageMapping
import org.springframework.messaging.handler.annotation.Payload
import org.springframework.stereotype.Controller
import java.security.Principal

@Controller
class StompController(
    private val chatMessageSendUseCase: ChatMessageSendUseCase,
    private val rateLimiter: RedisChatMessageRateLimiter,
) {

    @MessageMapping("/chat.send")
    fun chatMessage(@Payload @Valid request: StompChatMessageSendRequest, principal: Principal) {
        val command = request.toCommand()
        if (!rateLimiter.isAllowed(principal.name, command.roomId)) {
            throw ChatMessageRateLimitExceededException(command.clientMessageId)
        }

        chatMessageSendUseCase.send(command)
    }

    // @Valid 를 통과한 요청이라 값이 모두 있다.
    private fun StompChatMessageSendRequest.toCommand() = ChatMessageSendCommand(
        clientMessageId = clientMessageId!!,
        roomId = roomId!!,
        writerId = writerId!!,
        content = content!!,
    )
}
