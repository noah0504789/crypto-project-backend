package org.example.websocket.gateway.websocket.adapter.out.stomp

import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.messaging.MessageChannel
import org.springframework.messaging.converter.MessageConverter
import org.springframework.messaging.simp.SimpMessageHeaderAccessor
import org.springframework.messaging.simp.SimpMessageType
import org.springframework.stereotype.Component

/** 세션과 구독을 지정한 STOMP MESSAGE 를 clientOutboundChannel 로 직접 보낸다. */
@Component
class DirectStompSessionSender(
    @Qualifier("clientOutboundChannel") private val clientOutboundChannel: MessageChannel,
    @Qualifier("brokerMessageConverter") private val messageConverter: MessageConverter,
) {

    private val log = LoggerFactory.getLogger(javaClass)

    fun send(destination: String, sessionId: String, subscriptionId: String, payload: Any): Boolean {
        val accessor = SimpMessageHeaderAccessor.create(SimpMessageType.MESSAGE)
        accessor.sessionId = sessionId
        accessor.subscriptionId = subscriptionId
        accessor.destination = destination

        return try {
            val message = messageConverter.toMessage(payload, accessor.messageHeaders)
            message != null && clientOutboundChannel.send(message)
        } catch (e: Exception) {
            log.error("[stomp] direct send failed. destination={}, sessionId={}", destination, sessionId, e)
            false
        }
    }
}
