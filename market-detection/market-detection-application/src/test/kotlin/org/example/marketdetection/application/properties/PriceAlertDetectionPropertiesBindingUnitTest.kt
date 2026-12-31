package org.example.marketdetection.application.properties

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.autoconfigure.validation.ValidationAutoConfiguration
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.test.context.runner.ApplicationContextRunner

class PriceAlertDetectionPropertiesBindingUnitTest {

    @Test
    @DisplayName("retain-duplicates 를 생략하면 중복을 남기지 않는 설정으로 기동한다")
    fun bindsValidProperties() {
        runnerWith(VALID).run { context ->
            assertThat(context).hasNotFailed()
            assertThat(context).getBean(PriceAlertDetectionProperties::class.java)
                .hasFieldOrPropertyWithValue("windowMinutes", 3)
                .hasFieldOrPropertyWithValue("store.name", "upbit-ticker-store")
                .hasFieldOrPropertyWithValue("store.retainDuplicates", false)
        }
    }

    @ParameterizedTest
    @ValueSource(strings = ["window-minutes=0", "max-event-age=0s", "store.name= ", "store.retention=3m", "store.window-size=-1m"])
    @DisplayName("잘못된 값이면 기동하지 않는다")
    fun rejectsInvalidValues(property: String) {
        runnerWith(VALID + "price-alert-detection.$property").run { context -> assertThat(context).hasFailed() }
    }

    @ParameterizedTest
    @ValueSource(strings = ["window-minutes", "max-event-age", "store.name", "store.retention", "store.window-size", "store"])
    @DisplayName("필수 값이 빠지면 기동하지 않는다")
    fun rejectsMissingValues(missing: String) {
        runnerWith(VALID.filterNot { it.startsWith("price-alert-detection.$missing") })
            .run { context -> assertThat(context).hasFailed() }
    }

    private fun runnerWith(properties: List<String>): ApplicationContextRunner = ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration::class.java))
        .withUserConfiguration(PropertiesConfig::class.java)
        .withPropertyValues(*properties.toTypedArray())

    @EnableConfigurationProperties(PriceAlertDetectionProperties::class)
    class PropertiesConfig

    private companion object {
        val VALID = listOf(
            "price-alert-detection.window-minutes=3",
            "price-alert-detection.max-event-age=10s",
            "price-alert-detection.store.name=upbit-ticker-store",
            "price-alert-detection.store.retention=5m",
            "price-alert-detection.store.window-size=3m",
        )
    }
}
