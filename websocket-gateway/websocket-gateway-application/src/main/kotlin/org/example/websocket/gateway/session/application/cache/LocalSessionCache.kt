package org.example.websocket.gateway.session.application.cache

import org.springframework.stereotype.Component
import java.util.concurrent.ConcurrentHashMap

/**
 * 이 인스턴스에 붙은 세션과 그 구독. 넷 다 캐시가 아니라 맵이다 — 상한 축출이 정리 경로를
 * 끊는 이유는 `docs/modules/WEBSOCKET_GATEWAY.md` §7.
 */
@Component
class LocalSessionCache {

    private val sessionToUser = ConcurrentHashMap<String, String>()
    private val userToSessions = ConcurrentHashMap<String, MutableSet<String>>()
    private val sessionToSubscriptions = ConcurrentHashMap<String, SessionSubscriptions>()
    private val roomToSessions = ConcurrentHashMap<String, MutableSet<String>>()

    fun register(sessionId: String, userId: String) {
        val previousUserId = sessionToUser.put(sessionId, userId)
        if (previousUserId != null && previousUserId != userId) {
            detachSession(previousUserId, sessionId)
        }

        userToSessions.computeIfAbsent(userId) { ConcurrentHashMap.newKeySet() }.add(sessionId)
    }

    fun findUserId(sessionId: String): String? = sessionToUser[sessionId]

    fun registerAckSubscription(sessionId: String, subscriptionId: String) {
        subscriptionsOf(sessionId).ackSubscriptionId = subscriptionId
    }

    fun findAckSubscriptionId(sessionId: String): String? = sessionToSubscriptions[sessionId]?.ackSubscriptionId

    fun registerBadgeSubscription(sessionId: String, subscriptionId: String) {
        subscriptionsOf(sessionId).badgeSubscriptionId = subscriptionId
    }

    fun findBadgeSubscriptionId(sessionId: String): String? = sessionToSubscriptions[sessionId]?.badgeSubscriptionId

    fun registerRoomSubscription(sessionId: String, subscriptionId: String, roomId: String) {
        roomToSessions.computeIfAbsent(roomId) { ConcurrentHashMap.newKeySet() }.add(sessionId)
        subscriptionsOf(sessionId).rooms[subscriptionId] = roomId
    }

    fun removeRoomSubscription(sessionId: String, subscriptionId: String) {
        val subscriptions = sessionToSubscriptions[sessionId] ?: return
        val roomId = subscriptions.rooms.remove(subscriptionId) ?: return

        // 한 세션이 같은 방을 여러 구독으로 열 수 있다. 남은 구독이 없을 때만 방에서 뗀다.
        if (!subscriptions.rooms.containsValue(roomId)) {
            detachRoom(sessionId, roomId)
        }
    }

    fun removeSubscription(sessionId: String, subscriptionId: String) {
        val subscriptions = sessionToSubscriptions[sessionId] ?: return
        if (subscriptions.ackSubscriptionId == subscriptionId) {
            subscriptions.ackSubscriptionId = null
        }
        if (subscriptions.badgeSubscriptionId == subscriptionId) {
            subscriptions.badgeSubscriptionId = null
        }

        removeRoomSubscription(sessionId, subscriptionId)
    }

    fun hasLocalSubscriber(roomId: String): Boolean = !roomToSessions[roomId].isNullOrEmpty()

    // toSet() 은 크기를 보고 나눠 읽어, 그 사이 세션이 빠지면 예외가 난다. copyOf 는 한 번에 복사한다.
    fun findSessions(userId: String): Set<String> =
        userToSessions[userId]?.let { java.util.Set.copyOf(it) } ?: emptySet()

    fun hasUser(userId: String): Boolean = !userToSessions[userId].isNullOrEmpty()

    fun sessionCount(): Int = sessionToUser.size

    fun subscribedRoomCount(): Int = roomToSessions.size

    // 구독을 먼저 걷어낸다. 세션이 어느 방에 있었는지는 이 항목에만 있어서 순서가 바뀌면 방에 죽은 세션이 남는다.
    fun remove(sessionId: String) {
        sessionToSubscriptions.remove(sessionId)?.rooms?.values?.forEach { roomId -> detachRoom(sessionId, roomId) }

        val userId = sessionToUser.remove(sessionId) ?: return
        detachSession(userId, sessionId)
    }

    private fun subscriptionsOf(sessionId: String): SessionSubscriptions =
        sessionToSubscriptions.computeIfAbsent(sessionId) { SessionSubscriptions() }

    // 마지막 구독자가 빠지면 방 항목까지 지운다. 남겨두면 아무도 듣지 않는 방으로 계속 발송한다.
    private fun detachRoom(sessionId: String, roomId: String) = roomToSessions.detach(roomId, sessionId)

    private fun detachSession(userId: String, sessionId: String) = userToSessions.detach(userId, sessionId)

    // 비었는지 확인하고 지우는 것을 한 번에 한다. 나눠 하면 그 사이 들어온 세션까지 함께 지워진다.
    private fun ConcurrentHashMap<String, MutableSet<String>>.detach(key: String, sessionId: String) {
        computeIfPresent(key) { _, sessions ->
            sessions.remove(sessionId)
            sessions.ifEmpty { null }
        }
    }

    /** 세션 하나가 들고 있는 구독. ACK 와 방 구독은 키도 수명도 같아 함께 둔다. */
    private class SessionSubscriptions {

        // ACK 를 brokerChannel 없이 보내려면 구독 ID 가 필요하다. 없으면 클라이언트가 프레임을 매칭하지 못한다.
        @Volatile
        var ackSubscriptionId: String? = null

        // 뱃지 직접 전송도 같은 이유로 구독 ID 를 함께 보관한다.
        @Volatile
        var badgeSubscriptionId: String? = null

        // UNSUBSCRIBE 프레임에는 목적지가 없고 구독 ID 만 온다. 그 ID 로 방을 되찾는다.
        val rooms = ConcurrentHashMap<String, String>()
    }
}
