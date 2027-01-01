package org.example.websocket.gateway.chatmessage.adapter.out.stomp

import io.micrometer.core.instrument.Counter
import io.micrometer.core.instrument.MeterRegistry
import org.example.common.enums.StompDestination
import org.example.common.properties.ApiPathProperties
import org.example.websocket.gateway.chatmessage.adapter.out.stomp.payload.StompChatMessageAckPayload
import org.example.websocket.gateway.chatmessage.application.port.out.ChatMessageAckPort
import org.example.websocket.gateway.chatmessage.application.service.result.ChatMessageAckResult
import org.example.websocket.gateway.session.application.cache.LocalSessionCache
import org.example.websocket.gateway.websocket.adapter.out.stomp.DirectStompSessionSender
import org.springframework.stereotype.Component

/**
 * ACK 를 brokerChannel 없이 clientOutboundChannel 로 직접 보낸다. 도입 근거는 PR #267 —
 * `convertAndSendToUser` 가 사용자 목적지를 세션 수만큼 brokerChannel 로 되돌려
 * 거절된 broker 태스크의 97% 가 ACK 였다.
 */
@Component
class DirectStompChatMessageAckAdapter(
    private val localSessionCache: LocalSessionCache,
    private val sessionSender: DirectStompSessionSender,
    apiPathProperties: ApiPathProperties,
    registry: MeterRegistry,
) : ChatMessageAckPort {

    private val ackDestination =
        apiPathProperties.stomp().userDestinationPrefix() + StompDestination.CHAT_ACK_QUEUE.destination()

    private val sent = Counter.builder("chat.message.ack.direct.sent")
        .description("brokerChannel 을 건너뛰고 보낸 ACK 프레임 수")
        .register(registry)
    private val failed = Counter.builder("chat.message.ack.direct.failed")
        .description("세션·구독 부재나 전송 오류로 직접 보내지 못한 ACK 수")
        .register(registry)

    override fun success(userId: String, result: ChatMessageAckResult) = send(
        userId,
        StompChatMessageAckPayload.ofSuccess(
            result.messageId,
            result.clientMessageId,
            result.success,
            result.timestamp,
        ),
    )

    override fun failure(userId: String, clientMessageId: String, errorCode: String) =
        send(userId, StompChatMessageAckPayload.ofFailure(clientMessageId, errorCode))

    private fun send(userId: String, payload: StompChatMessageAckPayload) {
        var sentAny = false

        for (sessionId in localSessionCache.findSessions(userId)) {
            val subscriptionId = localSessionCache.findAckSubscriptionId(sessionId) ?: continue
            if (sessionSender.send(ackDestination, sessionId, subscriptionId, payload)) {
                sent.increment()
                sentAny = true
            }
        }

        if (!sentAny) {
            failed.increment()
        }
    }
}
