package org.example.apigateway.ratelimit

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.autoconfigure.validation.ValidationAutoConfiguration
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.test.context.runner.ApplicationContextRunner

class GatewayRateLimitPropertiesBindingUnitTest {

    @Test
    @DisplayName("모든 Bucket 이 올바르면 기동한다")
    fun bindsValidProperties() {
        runnerWith(VALID).run { context -> assertThat(context).hasNotFailed() }
    }

    @ParameterizedTest
    @ValueSource(strings = ["replenish-rate=0", "burst-capacity=-1", "requested-tokens=0", "burst-capacity=59"])
    @DisplayName("Bucket 값이 잘못되면 기동하지 않는다")
    fun rejectsInvalidBucket(property: String) {
        runnerWith(VALID + "gateway.rate-limit.sign-up.$property").run { context -> assertThat(context).hasFailed() }
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "sign-up", "oauth2-authorization", "oauth2-callback", "token-refresh", "logout",
            "websocket-handshake", "command", "query", "public-query", "query.replenish-rate",
        ],
    )
    @DisplayName("Bucket 이나 그 값이 빠지면 기동하지 않는다")
    fun rejectsMissingValues(missing: String) {
        runnerWith(VALID.filterNot { it.startsWith("gateway.rate-limit.$missing") })
            .run { context -> assertThat(context).hasFailed() }
    }

    private fun runnerWith(properties: List<String>): ApplicationContextRunner = ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration::class.java))
        .withUserConfiguration(PropertiesConfig::class.java)
        .withPropertyValues(*properties.toTypedArray())

    @EnableConfigurationProperties(GatewayRateLimitProperties::class)
    class PropertiesConfig

    private companion object {
        val VALID = listOf(
            "sign-up", "oauth2-authorization", "oauth2-callback", "token-refresh", "logout",
            "websocket-handshake", "command", "query", "public-query",
        ).flatMap { bucket ->
            listOf("replenish-rate=5", "burst-capacity=120", "requested-tokens=60")
                .map { "gateway.rate-limit.$bucket.$it" }
        }
    }
}
