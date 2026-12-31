package org.example.marketdetection.application.properties

import jakarta.validation.Valid
import jakarta.validation.constraints.AssertTrue
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Positive
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.validation.annotation.Validated
import java.time.Duration

@ConfigurationProperties(prefix = "price-alert-detection")
@Validated
data class PriceAlertDetectionProperties(
    @field:Positive val windowMinutes: Int,
    val maxEventAge: Duration,
    @field:Valid val store: Store,
) {

    fun windowDuration(): Duration = Duration.ofMinutes(windowMinutes.toLong())

    @AssertTrue(message = "max-event-age must be positive")
    fun isMaxEventAgePositive(): Boolean = isPositive(maxEventAge)

    @AssertTrue(message = "store durations must be positive and retention must exceed the detection window by at least the minimum margin")
    fun isStoreDurationValid(): Boolean =
        isPositive(store.retention) &&
            isPositive(store.windowSize) &&
            store.retention >= store.windowSize &&
            store.retention >= windowDuration() + RETENTION_MIN_MARGIN

    private fun isPositive(duration: Duration): Boolean = !duration.isZero && !duration.isNegative

    data class Store(
        @field:NotBlank val name: String,
        val retention: Duration,
        val windowSize: Duration,
        val retainDuplicates: Boolean = false,
    )

    companion object {

        /**
         * retention 이 탐지 window 를 넘어야 하는 최소 여유. 둘이 같으면 조회 범위의 가장 오래된 표본이
         * 조회 시점에 이미 만료 경계라 여유가 0 이다.
         */
        @JvmField
        val RETENTION_MIN_MARGIN: Duration = Duration.ofMinutes(1)
    }
}
