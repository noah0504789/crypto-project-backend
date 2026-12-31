package org.example.upbitconnector.application.properties

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.autoconfigure.validation.ValidationAutoConfiguration
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import java.time.Duration

class UpbitPropertiesBindingUnitTest {

    @Test
    @DisplayName("올바른 설정이면 값을 그대로 담아 기동한다")
    fun bindsValidProperties() {
        runnerWith(VALID).run { context ->
            assertThat(context).hasNotFailed()
            assertThat(context).getBean(UpbitProperties::class.java)
                .hasFieldOrPropertyWithValue("websocket.url", "wss://example.invalid/websocket/v1")
                .hasFieldOrPropertyWithValue("websocket.tickerPublishInterval", Duration.ofSeconds(7))
        }
    }

    @ParameterizedTest
    @ValueSource(strings = ["url= ", "ticket= ", "ticker-publish-interval=0s", "reconnect-min-backoff=31s"])
    @DisplayName("잘못된 값이면 기동하지 않는다")
    fun rejectsInvalidValues(property: String) {
        runnerWith(VALID + "upbit.websocket.$property").run { context -> assertThat(context).hasFailed() }
    }

    @ParameterizedTest
    @ValueSource(strings = ["url", "ticket", "ticker-publish-interval", "reconnect-min-backoff", "reconnect-max-backoff", ""])
    @DisplayName("필수 값이 빠지면 기동하지 않는다")
    fun rejectsMissingValues(missing: String) {
        runnerWith(VALID.filterNot { it.startsWith("upbit.websocket.$missing") })
            .run { context -> assertThat(context).hasFailed() }
    }

    private fun runnerWith(properties: List<String>): ApplicationContextRunner = ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration::class.java))
        .withUserConfiguration(PropertiesConfig::class.java)
        .withPropertyValues(*properties.toTypedArray())

    @EnableConfigurationProperties(UpbitProperties::class)
    class PropertiesConfig

    private companion object {
        val VALID = listOf(
            "upbit.websocket.url=wss://example.invalid/websocket/v1",
            "upbit.websocket.ticket=test",
            "upbit.websocket.ticker-publish-interval=7s",
            "upbit.websocket.reconnect-min-backoff=1s",
            "upbit.websocket.reconnect-max-backoff=30s",
        )
    }
}
