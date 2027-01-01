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
        assertThat(validator.validate(properties(0, Duration.ofSeconds(10), minutes(5), minutes(3))).map { it.propertyPath.toString() })
            .containsExactly("windowMinutes")

        assertThat(validator.validate(properties(3, Duration.ZERO, minutes(5), minutes(3))).map { it.propertyPath.toString() })
            .containsExactly("maxEventAgePositive")

        assertThat(validator.validate(properties(3, Duration.ofSeconds(10), Duration.ZERO, minutes(3))).map { it.propertyPath.toString() })
            .containsExactly("storeDurationValid")

        assertThat(validator.validate(properties(3, Duration.ofSeconds(10), minutes(2), minutes(3))).map { it.propertyPath.toString() })
            .containsExactly("storeDurationValid")

        assertThat(validator.validate(properties(5, Duration.ofSeconds(10), minutes(3), minutes(3))).map { it.propertyPath.toString() })
            .containsExactly("storeDurationValid")

        assertThat(validator.validate(properties(3, Duration.ofSeconds(10), minutes(5), minutes(3))))
            .isEmpty()
    }

    @Test
    @DisplayName("retention이 탐지 window와 같으면 여유가 0이라 거부한다")
    fun retentionEqualToDetectionWindowIsRejected() {
        assertThat(validator.validate(properties(3, Duration.ofSeconds(10), minutes(3), minutes(3))).map { it.propertyPath.toString() })
            .containsExactly("storeDurationValid")
    }

    @Test
    @DisplayName("retention이 탐지 window + 최소 여유면 통과한다")
    fun retentionAtMinimumMarginIsAccepted() {
        val atFloor = minutes(3).plus(PriceAlertDetectionProperties.RETENTION_MIN_MARGIN)

        assertThat(validator.validate(properties(3, Duration.ofSeconds(10), atFloor, minutes(3))))
            .isEmpty()
    }

    private fun properties(windowMinutes: Int, maxEventAge: Duration, retention: Duration, windowSize: Duration): PriceAlertDetectionProperties {
        return PriceAlertDetectionProperties(
            windowMinutes,
            maxEventAge,
            PriceAlertDetectionProperties.Store("upbit-ticker-store", retention, windowSize, false),
        )
    }

    private fun minutes(minutes: Long) = Duration.ofMinutes(minutes)
}
