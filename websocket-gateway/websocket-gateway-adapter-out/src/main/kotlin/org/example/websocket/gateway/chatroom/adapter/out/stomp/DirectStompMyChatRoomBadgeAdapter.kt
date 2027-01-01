package org.example.websocket.gateway.chatroom.adapter.out.stomp

import io.micrometer.core.instrument.Counter
import io.micrometer.core.instrument.MeterRegistry
import org.example.common.enums.StompDestination
import org.example.common.properties.ApiPathProperties
import org.example.websocket.gateway.chatroom.adapter.out.stomp.payload.StompMyChatRoomBadgePayload
import org.example.websocket.gateway.chatroom.application.port.out.MyChatRoomBadgePort
import org.example.websocket.gateway.chatroom.application.service.command.MyChatRoomBadgeCommand
import org.example.websocket.gateway.session.application.cache.LocalSessionCache
import org.example.websocket.gateway.websocket.adapter.out.stomp.DirectStompSessionSender
import org.springframework.stereotype.Component

/** 뱃지를 brokerChannel 없이 로컬 세션의 clientOutboundChannel 로 직접 보낸다. */
@Component
class DirectStompMyChatRoomBadgeAdapter(
    private val localSessionCache: LocalSessionCache,
    private val sessionSender: DirectStompSessionSender,
    apiPathProperties: ApiPathProperties,
    registry: MeterRegistry,
) : MyChatRoomBadgePort {

    private val badgeDestination =
        apiPathProperties.stomp().userDestinationPrefix() + StompDestination.CHAT_ROOM_BADGE_QUEUE.destination()

    private val sent = Counter.builder("chat.badge.direct.sent")
        .description("brokerChannel 을 건너뛰고 보낸 뱃지 프레임 수")
        .register(registry)
    private val skipped = Counter.builder("chat.badge.direct.skipped")
        .description("로컬 세션이 없어 정상적으로 건너뛴 뱃지 대상 사용자 수")
        .register(registry)
    private val failed = Counter.builder("chat.badge.direct.failed")
        .description("로컬 세션은 있지만 구독 부재나 전송 오류로 직접 보내지 못한 뱃지 대상 사용자 수")
        .register(registry)

    override fun send(command: MyChatRoomBadgeCommand, txId: String): Boolean {
        val payload = StompMyChatRoomBadgePayload.from(command)
        var sentAny = false

        for (memberId in command.memberIds) {
            when (sendToUser(memberId, payload)) {
                SendResult.SENT -> sentAny = true
                SendResult.SKIPPED -> skipped.increment()
                SendResult.FAILED -> failed.increment()
            }
        }

        return sentAny
    }

    private fun sendToUser(userId: String, payload: StompMyChatRoomBadgePayload): SendResult {
        val sessions = localSessionCache.findSessions(userId)
        if (sessions.isEmpty()) {
            return SendResult.SKIPPED
        }

        // 구독이 빠진 세션이 하나라도 있으면 아무에게도 보내지 않으려고, 보내기 전에 모두 확인한다.
        val targets = sessions.map { sessionId ->
            val subscriptionId = localSessionCache.findBadgeSubscriptionId(sessionId) ?: return SendResult.FAILED
            sessionId to subscriptionId
        }

        for ((sessionId, subscriptionId) in targets) {
            if (!sessionSender.send(badgeDestination, sessionId, subscriptionId, payload)) {
                return SendResult.FAILED
            }
            sent.increment()
        }

        return SendResult.SENT
    }

    private enum class SendResult {
        SENT,
        SKIPPED,
        FAILED,
    }
}
