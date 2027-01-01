package org.example.websocket.gateway.websocket.adapter.out.config

import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import org.assertj.core.api.Assertions.assertThat
import org.example.websocket.gateway.chatmessage.adapter.out.metrics.MetricsChatMessageAdapter
import org.example.websocket.gateway.chatmessage.adapter.out.stomp.ChatMessageBatchProperties
import org.example.websocket.gateway.chatmessage.application.exception.ChatMessageCommandFailureCode
import org.example.websocket.gateway.chatroom.adapter.out.stomp.BadgeCoalesceProperties
import org.example.websocket.gateway.session.adapter.out.properties.SessionProperties
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import java.time.Duration

class OutboundConfigUnitTest {

    private val properties = listOf(
        "websocket.session.ttl=3m",
        "websocket.badge.coalesce.window-ms=200",
        "websocket.chat-message.batch.window-ms=100",
        "websocket.chat-message.batch.max-batch-size=300",
    )
    private val runner = runnerWith(properties)

    @Test
    @DisplayName("전송 설정 값을 그대로 읽는다")
    fun bind() {
        runner.run { context ->
            assertThat(context.getBean(SessionProperties::class.java)).isEqualTo(SessionProperties(Duration.ofMinutes(3)))
            assertThat(context.getBean(BadgeCoalesceProperties::class.java)).isEqualTo(BadgeCoalesceProperties(200L))
            assertThat(context.getBean(ChatMessageBatchProperties::class.java))
                .isEqualTo(ChatMessageBatchProperties(100L, 300))
        }
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "websocket.session.ttl=",
            "websocket.badge.coalesce.window-ms=0",
            "websocket.chat-message.batch.window-ms=-1",
            "websocket.chat-message.batch.max-batch-size=0",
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

    @Test
    @DisplayName("저장·삭제 실패를 정해진 지표 이름과 태그로 센다")
    fun metrics() {
        val registry = SimpleMeterRegistry()
        val sut = MetricsChatMessageAdapter(registry)

        sut.recordSaveFailure(ChatMessageCommandFailureCode.UNAVAILABLE)
        sut.recordHardDeleteFailure(ChatMessageCommandFailureCode.INTERNAL)

        listOf("save" to "UNAVAILABLE", "hardDelete" to "INTERNAL").forEach { (method, code) ->
            val counter = registry.get("ws.grpc.client.errors")
                .tags("target", "chat-service", "method", method, "code", code)
                .counter()
            assertThat(counter.count()).isEqualTo(1.0)
        }
    }

    private fun runnerWith(properties: List<String>) = ApplicationContextRunner()
        .withUserConfiguration(Config::class.java)
        .withPropertyValues(*properties.toTypedArray())

    @EnableConfigurationProperties(
        SessionProperties::class,
        BadgeCoalesceProperties::class,
        ChatMessageBatchProperties::class,
    )
    class Config
}
