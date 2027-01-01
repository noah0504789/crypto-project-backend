package org.example.market.client

import org.assertj.core.api.Assertions.assertThat
import org.example.grpc.market.GrpcFindPriceAlertReceiversResponse
import org.example.market.client.properties.GrpcMarketClientProperties
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.autoconfigure.validation.ValidationAutoConfiguration
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import java.math.BigDecimal
import java.time.Duration

class GrpcMarketClientUnitTest {

    private val runner = ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration::class.java))
        .withUserConfiguration(PropertiesConfig::class.java)

    @Test
    @DisplayName("deadline 을 읽어 밀리초로 바꾼다")
    fun bindsDeadline() {
        runner.withPropertyValues("app.grpc.market-client.deadline=3500ms").run { context ->
            assertThat(context.getBean(GrpcMarketClientProperties::class.java).deadlineMillis()).isEqualTo(3500)
        }
    }

    @Test
    @DisplayName("deadline 이 없으면 기동하지 않는다")
    fun rejectsMissingDeadline() {
        runner.run { context -> assertThat(context).hasFailed() }
    }

    @Test
    @DisplayName("종목 코드나 변화율이 비면 서버를 부르지 않고 빈 응답을 돌려준다")
    fun skipsCallForBlankInput() {
        val client = GrpcPriceAlertSettingClient(GrpcMarketClientProperties(Duration.ofSeconds(1)))
        val empty = GrpcFindPriceAlertReceiversResponse.getDefaultInstance()

        assertThat(client.findReceiverIds(null, BigDecimal.ONE).join()).isEqualTo(empty)
        assertThat(client.findReceiverIds(" ", BigDecimal.ONE).join()).isEqualTo(empty)
        assertThat(client.findReceiverIds("KRW-BTC", null).join()).isEqualTo(empty)
    }

    @EnableConfigurationProperties(GrpcMarketClientProperties::class)
    class PropertiesConfig
}
