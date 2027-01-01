package org.example.websocket.gateway.adapter.`in`.websocket

import io.micrometer.core.instrument.Gauge
import io.micrometer.core.instrument.MeterRegistry
import org.example.common.enums.StompDestination
import org.example.common.properties.ApiPathProperties
import org.example.websocket.gateway.session.application.cache.LocalSessionCache
import org.example.websocket.gateway.session.application.out.SessionLocationPort
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.event.EventListener
import org.springframework.messaging.simp.stomp.StompHeaderAccessor
import org.springframework.stereotype.Component
import org.springframework.web.socket.messaging.SessionConnectEvent
import org.springframework.web.socket.messaging.SessionDisconnectEvent
import org.springframework.web.socket.messaging.SessionSubscribeEvent
import org.springframework.web.socket.messaging.SessionUnsubscribeEvent
import java.util.concurrent.atomic.AtomicInteger

@Component
class WebSocketSessionEventHandler(
    registry: MeterRegistry,
    private val localSessionCache: LocalSessionCache,
    private val sessionLocationPort: SessionLocationPort,
    apiPathProperties: ApiPathProperties,
) {

    private val log = LoggerFactory.getLogger(javaClass)

    @Value("\${app.instance-id}")
    private var instanceId: String = ""

    private val activeSessions = AtomicInteger(0)
    private val ackDestination =
        apiPathProperties.stomp().userDestinationPrefix() + StompDestination.CHAT_ACK_QUEUE.destination()
    private val badgeDestination =
        apiPathProperties.stomp().userDestinationPrefix() + StompDestination.CHAT_ROOM_BADGE_QUEUE.destination()

    init {
        Gauge.builder("ws_active_sessions", activeSessions) { it.get().toDouble() }
            .description("Current active WebSocket sessions")
            .register(registry)

        // 축출 없는 맵이라 크기를 노출한다. ws_active_sessions 와 벌어지면 세션 정리가 안 되고 있다는 신호다.
        Gauge.builder("ws_local_sessions", localSessionCache) { it.sessionCount().toDouble() }
            .description("Sessions tracked by this instance")
            .register(registry)
        Gauge.builder("ws_local_subscribed_rooms", localSessionCache) { it.subscribedRoomCount().toDouble() }
            .description("Chat rooms with at least one local subscriber")
            .register(registry)
    }

    @EventListener
    fun handleConnect(event: SessionConnectEvent) {
        val accessor = StompHeaderAccessor.wrap(event.message)
        val sessionId = accessor.sessionId
        val userId = accessor.user?.name

        if (sessionId == null || userId == null) {
            log.warn("[ws] connect ignored. instance-index={}, userId={}, sessionId={}", instanceId, userId, sessionId)
            return
        }

        val isNewSession = localSessionCache.findUserId(sessionId) == null

        localSessionCache.register(sessionId, userId)
        sessionLocationPort.save(userId, sessionId, instanceId)

        if (isNewSession) {
            activeSessions.incrementAndGet()
        }

        log.debug(
            "[ws] connected instance-index={}, userId={}, sessionId={}, newSession={}, activeSessions={}",
            instanceId,
            userId,
            sessionId,
            isNewSession,
            activeSessions.get(),
        )
    }

    @EventListener
    fun handleSubscribe(event: SessionSubscribeEvent) {
        val accessor = StompHeaderAccessor.wrap(event.message)
        val sessionId = accessor.sessionId ?: return
        val userId = localSessionCache.findUserId(sessionId) ?: return

        sessionLocationPort.refreshTtl(userId)

        accessor.subscriptionId?.let { registerSubscription(sessionId, it, accessor.destination) }

        log.debug(
            "[ws] ttl refreshed by subscribe. instance-index={}, userId={}, sessionId={}",
            instanceId,
            userId,
            sessionId,
        )
    }

    private fun registerSubscription(sessionId: String, subscriptionId: String, destination: String?) {
        // ACK 를 brokerChannel 없이 직접 보내려면 구독 ID 가 필요하다. 여기서만 얻을 수 있다.
        if (destination == ackDestination) {
            localSessionCache.registerAckSubscription(sessionId, subscriptionId)
        }
        if (destination == badgeDestination) {
            localSessionCache.registerBadgeSubscription(sessionId, subscriptionId)
        }

        // 방 브로드캐스트를 보낼지 판정할 근거다. 이게 없으면 발신자가 멤버 목록을 실어 보내야 한다.
        val roomId: String? = StompDestination.CHAT_ROOM_PREFIX.uriOf(destination)
        if (roomId != null) {
            localSessionCache.registerRoomSubscription(sessionId, subscriptionId, roomId)
        }
    }

    @EventListener
    fun handleUnsubscribe(event: SessionUnsubscribeEvent) {
        val accessor = StompHeaderAccessor.wrap(event.message)
        val sessionId = accessor.sessionId ?: return
        val subscriptionId = accessor.subscriptionId ?: return

        localSessionCache.removeSubscription(sessionId, subscriptionId)
    }

    @EventListener
    fun handleDisconnect(event: SessionDisconnectEvent) {
        val sessionId = StompHeaderAccessor.wrap(event.message).sessionId
        if (sessionId == null) {
            log.warn("[ws] disconnect ignored. instance-index={}, reason=sessionId-null", instanceId)
            return
        }

        val userId = localSessionCache.findUserId(sessionId)
        if (userId != null) {
            sessionLocationPort.deleteIfServerMatches(userId, sessionId, instanceId)
            localSessionCache.remove(sessionId)
            activeSessions.updateAndGet { maxOf(0, it - 1) }
        }

        log.debug(
            "[ws] disconnected instance-index={}, userId={}, sessionId={}, activeSessions={}",
            instanceId,
            userId ?: "unknown",
            sessionId,
            activeSessions.get(),
        )
    }
}
