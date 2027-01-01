package org.example.websocket.gateway.adapter.`in`.websocket

import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import org.assertj.core.api.Assertions.assertThat
import org.example.common.properties.ApiPathProperties
import org.example.websocket.gateway.session.application.cache.LocalSessionCache
import org.example.websocket.gateway.session.application.out.SessionLocationPort
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.BDDMockito.then
import org.mockito.Mockito.mock
import org.mockito.Mockito.times
import org.springframework.messaging.Message
import org.springframework.messaging.simp.stomp.StompCommand
import org.springframework.messaging.simp.stomp.StompHeaderAccessor
import org.springframework.messaging.support.MessageBuilder
import org.springframework.test.util.ReflectionTestUtils
import org.springframework.web.socket.CloseStatus
import org.springframework.web.socket.messaging.SessionConnectEvent
import org.springframework.web.socket.messaging.SessionDisconnectEvent
import org.springframework.web.socket.messaging.SessionSubscribeEvent
import org.springframework.web.socket.messaging.SessionUnsubscribeEvent
import java.security.Principal

class WebSocketSessionLifecycleUnitTest {

    private val registry = SimpleMeterRegistry()
    private val cache = LocalSessionCache()
    private val port = mock(SessionLocationPort::class.java)
    private val sut = WebSocketSessionEventHandler(
        registry,
        cache,
        port,
        ApiPathProperties(
            null, ApiPathProperties.Stomp("/msg", "/user"), null, null, null, null, null, null, null, null, null,
        ),
    ).also { ReflectionTestUtils.setField(it, "instanceId", "server-1") }

    @Test
    @DisplayName("연결하면 세션 위치를 저장하고, 같은 세션은 한 번만 센다")
    fun connect() {
        repeat(2) { sut.handleConnect(SessionConnectEvent(this, message(StompCommand.CONNECT, user = "u"))) }

        assertThat(cache.findUserId("s")).isEqualTo("u")
        then(port).should(times(2)).save("u", "s", "server-1")
        assertThat(gauge("ws_active_sessions")).isEqualTo(1.0)
        assertThat(gauge("ws_local_sessions")).isEqualTo(1.0)
    }

    @Test
    @DisplayName("사용자나 세션 ID가 없는 연결은 무시한다")
    fun connectIgnored() {
        sut.handleConnect(SessionConnectEvent(this, message(StompCommand.CONNECT)))
        sut.handleConnect(SessionConnectEvent(this, message(StompCommand.CONNECT, session = null, user = "u")))

        then(port).shouldHaveNoInteractions()
        assertThat(gauge("ws_active_sessions")).isZero()
    }

    @Test
    @DisplayName("구독하면 TTL을 갱신하고 방과 ACK 구독을 기억하며, 해제하면 지운다")
    fun subscribe() {
        cache.register("s", "u")

        sut.handleSubscribe(
            SessionSubscribeEvent(this, message(StompCommand.SUBSCRIBE, "/topic/chat/r", subscription = "room-sub")),
        )
        sut.handleSubscribe(
            SessionSubscribeEvent(
                this,
                message(StompCommand.SUBSCRIBE, "/user/queue/chat/ack", subscription = "ack-sub"),
            ),
        )
        sut.handleSubscribe(SessionSubscribeEvent(this, message(StompCommand.SUBSCRIBE, subscription = "none")))

        then(port).should(times(3)).refreshTtl("u")
        assertThat(cache.hasLocalSubscriber("r")).isTrue()
        assertThat(cache.findAckSubscriptionId("s")).isEqualTo("ack-sub")
        assertThat(gauge("ws_local_subscribed_rooms")).isEqualTo(1.0)

        sut.handleUnsubscribe(
            SessionUnsubscribeEvent(this, message(StompCommand.UNSUBSCRIBE, subscription = "room-sub")),
        )
        assertThat(cache.hasLocalSubscriber("r")).isFalse()
    }

    @Test
    @DisplayName("모르는 세션이나 구독 ID가 없는 구독은 기억하지 않는다")
    fun subscribeIgnored() {
        sut.handleSubscribe(SessionSubscribeEvent(this, message(StompCommand.SUBSCRIBE, "/topic/chat/r", "sub")))
        then(port).shouldHaveNoInteractions()

        cache.register("s", "u")
        sut.handleSubscribe(SessionSubscribeEvent(this, message(StompCommand.SUBSCRIBE, "/topic/chat/r")))
        then(port).should().refreshTtl("u")
        assertThat(cache.hasLocalSubscriber("r")).isFalse()
    }

    @Test
    @DisplayName("끊기면 이 서버의 세션 위치만 지우고, 두 번 끊겨도 세션 수가 음수가 되지 않는다")
    fun disconnect() {
        sut.handleConnect(SessionConnectEvent(this, message(StompCommand.CONNECT, user = "u")))

        repeat(2) {
            sut.handleDisconnect(
                SessionDisconnectEvent(this, message(StompCommand.DISCONNECT), "s", CloseStatus.NORMAL),
            )
        }

        then(port).should().deleteIfServerMatches("u", "s", "server-1")
        assertThat(cache.hasUser("u")).isFalse()
        assertThat(gauge("ws_active_sessions")).isZero()
    }

    private fun gauge(name: String): Double = registry.get(name).gauge().value()

    private fun message(
        command: StompCommand,
        destination: String? = null,
        subscription: String? = null,
        session: String? = "s",
        user: String? = null,
    ): Message<ByteArray> {
        val accessor = StompHeaderAccessor.create(command)
        session?.let { accessor.sessionId = it }
        subscription?.let { accessor.subscriptionId = it }
        destination?.let { accessor.destination = it }
        user?.let { name -> accessor.user = Principal { name } }
        return MessageBuilder.createMessage(ByteArray(0), accessor.messageHeaders)
    }
}
