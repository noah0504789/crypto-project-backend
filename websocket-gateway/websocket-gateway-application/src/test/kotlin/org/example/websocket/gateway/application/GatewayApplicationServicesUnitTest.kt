package org.example.websocket.gateway.application

import org.assertj.core.api.Assertions.assertThat
import org.example.websocket.gateway.chatmessage.application.exception.ChatMessageCommandException
import org.example.websocket.gateway.chatmessage.application.exception.ChatMessageCommandFailureCode
import org.example.websocket.gateway.chatmessage.application.port.out.ChatMessageBroadcastPort
import org.example.websocket.gateway.chatmessage.application.service.ChatMessageBroadcastService
import org.example.websocket.gateway.chatmessage.application.service.command.ChatMessageBroadcastCommand
import org.example.websocket.gateway.chatroom.application.port.out.MyChatRoomBadgePort
import org.example.websocket.gateway.chatroom.application.service.MyChatRoomBadgeSendService
import org.example.websocket.gateway.chatroom.application.service.command.MyChatRoomBadgeCommand
import org.example.websocket.gateway.notification.application.port.out.WebNotificationPort
import org.example.websocket.gateway.notification.application.service.WebNotificationSendService
import org.example.websocket.gateway.notification.application.service.command.WebNotificationCommand
import org.example.websocket.gateway.session.application.cache.LocalSessionCache
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.BDDMockito.then
import org.mockito.Mockito.mock
import java.util.concurrent.CompletionException

class GatewayApplicationServicesUnitTest {

    @Test
    @DisplayName("채팅·뱃지·알림 명령을 같은 트랜잭션 ID로 전송 포트에 넘긴다")
    fun delegatesToPorts() {
        val broadcastPort = mock(ChatMessageBroadcastPort::class.java)
        val badgePort = mock(MyChatRoomBadgePort::class.java)
        val notificationPort = mock(WebNotificationPort::class.java)
        val message = ChatMessageBroadcastCommand("m", "r", "w", "c", 1L, null)
        val badge = MyChatRoomBadgeCommand("r", setOf("u"), null, null)
        val notification = WebNotificationCommand("u", "n", "SYSTEM", "t", "b", 1L, null, listOf(), null)

        ChatMessageBroadcastService(broadcastPort).broadcast(message, "tx")
        MyChatRoomBadgeSendService(badgePort).send(badge, "tx")
        WebNotificationSendService(notificationPort).send(notification, "tx")

        then(broadcastPort).should().broadcast(message, "tx")
        then(badgePort).should().send(badge, "tx")
        then(notificationPort).should().send(notification, "tx")
    }

    @Test
    @DisplayName("실패 코드는 원인 사슬에서 찾고, 없으면 UNKNOWN이다")
    fun resolvesFailureCode() {
        val failure = ChatMessageCommandException(ChatMessageCommandFailureCode.UNAVAILABLE, RuntimeException("x"))

        assertThat(failure).hasMessage("UNAVAILABLE")
        assertThat(ChatMessageCommandException.resolveCode(CompletionException(failure)))
            .isEqualTo(ChatMessageCommandFailureCode.UNAVAILABLE)
        assertThat(ChatMessageCommandException.resolveCode(RuntimeException("x")))
            .isEqualTo(ChatMessageCommandFailureCode.UNKNOWN)
        assertThat(ChatMessageCommandFailureCode.entries.filterNot { it.isRecordable })
            .containsExactly(ChatMessageCommandFailureCode.UNKNOWN)
    }

    @Test
    @DisplayName("조회한 세션 목록은 이후 변경에 영향받지 않는 복사본이다")
    fun sessionsAreSnapshot() {
        val cache = LocalSessionCache()
        cache.register("s1", "u")

        val sessions = cache.findSessions("u")
        cache.register("s2", "u")

        assertThat(sessions).containsExactly("s1")
        assertThat(cache.findSessions("u")).containsExactlyInAnyOrder("s1", "s2")
        assertThat(cache.findSessions("other")).isEmpty()
    }
}
