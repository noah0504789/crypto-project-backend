package org.example.websocket.gateway.chatmessage.adapter.out.stomp

import org.example.common.enums.StompDestination
import org.example.websocket.gateway.chatmessage.adapter.out.stomp.payload.StompChatMessageBatchPayload
import org.example.websocket.gateway.chatmessage.adapter.out.stomp.payload.StompChatMessagePayload
import org.example.websocket.gateway.chatmessage.application.port.out.ChatMessageBroadcastPort
import org.example.websocket.gateway.chatmessage.application.service.command.ChatMessageBroadcastCommand
import org.example.websocket.gateway.session.application.cache.LocalSessionCache
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.messaging.simp.SimpMessagingTemplate
import org.springframework.stereotype.Component

@Component
class StompChatMessageBroadcastAdapter(
    private val stompTemplate: SimpMessagingTemplate,
    private val localSessionCache: LocalSessionCache,
) : ChatMessageBroadcastPort {

    private val log = LoggerFactory.getLogger(javaClass)

    @Value("\${app.instance-id}")
    private var instanceId: String = ""

    override fun broadcast(command: ChatMessageBroadcastCommand, txId: String): Boolean {
        if (!hasLocalSubscriber(command.roomId)) {
            log.debug(
                "[stomp] skip. no local subscriber. txId={}, roomId={}, serverId={}",
                txId,
                command.roomId,
                instanceId,
            )
            return false
        }

        return sendChatMessage(command, txId)
    }

    fun hasLocalSubscriber(roomId: String): Boolean = localSessionCache.hasLocalSubscriber(roomId)

    /** 로컬 구독자 판정은 적재 시점에 이미 끝났다고 본다. */
    fun broadcastBatch(roomId: String, messages: List<StompChatMessagePayload>, txId: String): Boolean {
        val destination = StompDestination.CHAT_ROOM_PREFIX.destination(roomId)

        return try {
            stompTemplate.convertAndSend(destination, StompChatMessageBatchPayload(roomId, messages))
            log.debug(
                "[stomp] chat batch sent. txId={}, roomId={}, count={}, destination={}, serverId={}",
                txId,
                roomId,
                messages.size,
                destination,
                instanceId,
            )
            true
        } catch (e: Exception) {
            log.error(
                "[stomp] batch broadcast failed. txId={}, roomId={}, count={}, destination={}, serverId={}",
                txId,
                roomId,
                messages.size,
                destination,
                instanceId,
                e,
            )
            false
        }
    }

    private fun sendChatMessage(command: ChatMessageBroadcastCommand, txId: String): Boolean {
        val destination = StompDestination.CHAT_ROOM_PREFIX.destination(command.roomId)
        val payload = StompChatMessagePayload.from(command)

        return try {
            // 배칭이 꺼져도 봉투로 보낸다. 설정으로 껐다 켜도 wire 형식이 안 바뀐다.
            stompTemplate.convertAndSend(destination, StompChatMessageBatchPayload(command.roomId, listOf(payload)))
            log.debug(
                "[stomp] chat body sent. txId={}, roomId={}, messageId={}, destination={}, serverId={}",
                txId,
                command.roomId,
                command.messageId,
                destination,
                instanceId,
            )
            true
        } catch (e: Exception) {
            log.error(
                "[stomp] broadcast failed. txId={}, roomId={}, destination={}, serverId={}",
                txId,
                command.roomId,
                destination,
                instanceId,
                e,
            )
            false
        }
    }
}
