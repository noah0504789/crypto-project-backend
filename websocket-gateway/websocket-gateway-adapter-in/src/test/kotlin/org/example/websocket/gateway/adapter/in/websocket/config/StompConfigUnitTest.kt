package org.example.websocket.gateway.adapter.`in`.websocket.config

import com.fasterxml.jackson.databind.ObjectMapper
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.example.common.properties.ApiPathProperties
import org.example.websocket.gateway.adapter.`in`.websocket.stomp.ratelimit.ChatMessageRateLimitProperties
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.http.server.ServletServerHttpRequest
import org.springframework.messaging.simp.config.ChannelRegistration
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import org.springframework.test.util.ReflectionTestUtils
import org.springframework.web.socket.WebSocketHandler
import org.springframework.web.socket.config.annotation.StompEndpointRegistry
import org.springframework.web.socket.config.annotation.StompWebSocketEndpointRegistration
import org.springframework.web.socket.server.HandshakeHandler
import org.mockito.Answers
import org.mockito.ArgumentCaptor
import org.mockito.BDDMockito.given
import org.mockito.BDDMockito.then
import org.mockito.Mockito.mock
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import java.security.Principal

class StompConfigUnitTest {

    private val broker = ThreadPoolTaskExecutor()
    private val inbound = ThreadPoolTaskExecutor()
    private val outbound = ThreadPoolTaskExecutor()
    private val sut = StompConfig(
        broker,
        inbound,
        outbound,
        ObjectMapper(),
        ApiPathProperties(
            ApiPathProperties.Websocket("/ws-sockjs", "/ws-native", null, null, null, null, null, null),
            ApiPathProperties.Stomp("/msg", "/user"),
            null, null, null, null, null, null, null, null, null,
        ),
    )

    @Test
    @DisplayName("SockJS와 native endpoint를 열고 X-User-Id 헤더로 사용자를 정한다")
    fun endpoints() {
        val registration = mock(StompWebSocketEndpointRegistration::class.java, Answers.RETURNS_SELF)
        val registry = mock(StompEndpointRegistry::class.java)
        given(registry.addEndpoint("/ws-sockjs")).willReturn(registration)
        given(registry.addEndpoint("/ws-native")).willReturn(registration)

        sut.registerStompEndpoints(registry)

        then(registration).should().withSockJS()
        val handler = ArgumentCaptor.forClass(HandshakeHandler::class.java)
        verify(registration, times(2)).setHandshakeHandler(handler.capture())
        handler.allValues.forEach {
            assertThat(determineUser(it, "user-1").name).isEqualTo("user-1")
            listOf(null, " ").forEach { blank ->
                assertThatThrownBy { determineUser(it, blank) }
                    .isInstanceOf(RuntimeException::class.java)
                    .hasMessage("Missing X-User-Id")
            }
        }
    }

    @Test
    @DisplayName("인바운드와 아웃바운드 채널에 각자의 풀을 쓴다")
    fun channels() {
        val inboundChannel = mock(ChannelRegistration::class.java)
        val outboundChannel = mock(ChannelRegistration::class.java)

        sut.configureClientInboundChannel(inboundChannel)
        sut.configureClientOutboundChannel(outboundChannel)

        then(inboundChannel).should().taskExecutor(inbound)
        then(outboundChannel).should().taskExecutor(outbound)
    }

    private val properties = listOf("inbound", "broker", "outbound", "ack").flatMap {
        val prefix = "websocket.stomp.executor.$it"
        listOf("$prefix.core-size=1", "$prefix.max-size=2", "$prefix.queue-capacity=3")
    } + listOf(
        "app.rate-limit.chat-message.enabled=true",
        "app.rate-limit.chat-message.user.replenish-rate=3",
        "app.rate-limit.chat-message.user.burst-capacity=5",
        "app.rate-limit.chat-message.room.replenish-rate=30",
        "app.rate-limit.chat-message.room.burst-capacity=10",
    )
    private val runner = runnerWith(properties)

    @Test
    @DisplayName("풀과 전송 제한 설정을 그대로 읽는다")
    fun bind() {
        val pool = StompExecutorProperties.Pool(1, 2, 3)

        runner.run { context ->
            assertThat(context.getBean(StompExecutorProperties::class.java))
                .isEqualTo(StompExecutorProperties(pool, pool, pool, pool))
            assertThat(context.getBean(ChatMessageRateLimitProperties::class.java)).isEqualTo(
                ChatMessageRateLimitProperties(
                    true,
                    ChatMessageRateLimitProperties.Bucket(3, 5),
                    ChatMessageRateLimitProperties.Bucket(30, 10),
                ),
            )
        }
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "websocket.stomp.executor.ack.core-size=0",
            "websocket.stomp.executor.broker.queue-capacity=-1",
            "app.rate-limit.chat-message.enabled=",
            "app.rate-limit.chat-message.user.replenish-rate=0",
            "app.rate-limit.chat-message.room.burst-capacity=-1",
        ],
    )
    @DisplayName("값이 없거나 양수가 아니면 기동에 실패한다")
    fun rejectInvalid(property: String) {
        runner.withPropertyValues(property).run { assertThat(it).hasFailed() }
    }

    @Test
    @DisplayName("키가 하나라도 빠지면 기동에 실패한다")
    fun rejectMissing() {
        properties.forEach { missing ->
            runnerWith(properties - missing).run { assertThat(it).describedAs(missing).hasFailed() }
        }
    }

    private fun runnerWith(properties: List<String>) = ApplicationContextRunner()
        .withUserConfiguration(Config::class.java)
        .withPropertyValues(*properties.toTypedArray())

    private fun determineUser(handler: HandshakeHandler, userId: String?): Principal {
        val request = MockHttpServletRequest().apply { userId?.let { addHeader("X-User-Id", it) } }
        return ReflectionTestUtils.invokeMethod(
            handler,
            "determineUser",
            ServletServerHttpRequest(request),
            mock(WebSocketHandler::class.java),
            HashMap<String, Any>(),
        )!!
    }

    @EnableConfigurationProperties(StompExecutorProperties::class, ChatMessageRateLimitProperties::class)
    class Config
}
