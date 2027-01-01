package org.example.marketdetection.application.properties

import jakarta.validation.Validation
import java.time.Duration
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

class PriceAlertDetectionPropertiesUnitTest {

    private val validator = Validation.buildDefaultValidatorFactory().validator

    @Test
    @DisplayName("탐지 시간 설정은 양수이고 store retention이 모든 window를 포함해야 한다")
    fun detectionDurationSettingsMustBeValid() {
        assertThat(validator.validate(properties(windowMinutes = 0)).map { it.propertyPath.toString() })
            .containsExactly("windowMinutes")

        assertThat(validator.validate(properties(maxEventAge = Duration.ZERO)).map { it.propertyPath.toString() })
            .containsExactly("maxEventAgePositive")

        assertThat(validator.validate(properties(retention = Duration.ZERO)).map { it.propertyPath.toString() })
            .containsExactly("storeDurationValid")

        assertThat(validator.validate(properties(retention = minutes(2))).map { it.propertyPath.toString() })
            .containsExactly("storeDurationValid")

        assertThat(validator.validate(properties(windowMinutes = 5, retention = minutes(3))).map { it.propertyPath.toString() })
            .containsExactly("storeDurationValid")

        assertThat(validator.validate(properties()))
            .isEmpty()
    }

    @Test
    @DisplayName("retention이 탐지 window와 같으면 여유가 0이라 거부한다")
    fun retentionEqualToDetectionWindowIsRejected() {
        assertThat(validator.validate(properties(retention = minutes(3))).map { it.propertyPath.toString() })
            .containsExactly("storeDurationValid")
    }

    @Test
    @DisplayName("retention이 탐지 window + 최소 여유면 통과한다")
    fun retentionAtMinimumMarginIsAccepted() {
        val atFloor = minutes(3).plus(PriceAlertDetectionProperties.RETENTION_MIN_MARGIN)

        assertThat(validator.validate(properties(retention = atFloor)))
            .isEmpty()
    }

    private fun properties(
        windowMinutes: Int = 3,
        maxEventAge: Duration = Duration.ofSeconds(10),
        retention: Duration = minutes(5),
        windowSize: Duration = minutes(3),
    ): PriceAlertDetectionProperties =
        PriceAlertDetectionProperties(
            windowMinutes = windowMinutes,
            maxEventAge = maxEventAge,
            store = PriceAlertDetectionProperties.Store(
                name = "upbit-ticker-store",
                retention = retention,
                windowSize = windowSize,
            ),
        )

    private fun minutes(minutes: Long) = Duration.ofMinutes(minutes)
}
