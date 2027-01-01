package org.example.notification.application.service.properties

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

class PriceAlertNotificationPropertiesUnitTest {

    private val runner = ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration::class.java))
        .withUserConfiguration(PropertiesConfig::class.java)

    @Test
    @DisplayName("최대 지연 시간과 묶음 크기를 읽는다")
    fun binds() {
        runner.withPropertyValues(MAX_AGE, "$CHUNK=500").run { context ->
            assertThat(context.getBean(PriceAlertNotificationProperties::class.java))
                .isEqualTo(PriceAlertNotificationProperties(Duration.ofSeconds(10), 500))
        }
    }

    @ParameterizedTest
    @ValueSource(strings = [MAX_AGE, "$CHUNK=500"])
    @DisplayName("둘 중 하나라도 없으면 기동하지 않는다")
    fun rejectsMissing(onlyProperty: String) {
        runner.withPropertyValues(onlyProperty).run { context -> assertThat(context).hasFailed() }
    }

    @Test
    @DisplayName("묶음 크기가 0 이면 기동하지 않는다")
    fun rejectsZeroChunk() {
        runner.withPropertyValues(MAX_AGE, "$CHUNK=0").run { context -> assertThat(context).hasFailed() }
    }

    @EnableConfigurationProperties(PriceAlertNotificationProperties::class)
    class PropertiesConfig

    private companion object {
        const val MAX_AGE = "notification.price-alert.max-event-age=10s"
        const val CHUNK = "notification.price-alert.recipient-chunk-size"
    }
}
