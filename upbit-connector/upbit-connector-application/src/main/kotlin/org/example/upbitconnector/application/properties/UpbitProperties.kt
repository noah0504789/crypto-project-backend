package org.example.upbitconnector.application.properties

import jakarta.validation.Valid
import jakarta.validation.constraints.AssertTrue
import jakarta.validation.constraints.NotBlank
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.validation.annotation.Validated
import java.time.Duration

@ConfigurationProperties(prefix = "upbit")
@Validated
data class UpbitProperties(@field:Valid val websocket: Websocket) {

    data class Websocket(
        @field:NotBlank val url: String,
        @field:NotBlank val ticket: String,
        val tickerPublishInterval: Duration,
        val reconnectMinBackoff: Duration,
        val reconnectMaxBackoff: Duration,
    ) {

        @AssertTrue(message = "ticker-publish-interval must be positive")
        fun isTickerPublishIntervalPositive(): Boolean = isPositive(tickerPublishInterval)

        @AssertTrue(message = "reconnect backoff must be positive and max must be greater than or equal to min")
        fun isReconnectBackoffValid(): Boolean =
            isPositive(reconnectMinBackoff) &&
                isPositive(reconnectMaxBackoff) &&
                reconnectMaxBackoff >= reconnectMinBackoff

        private fun isPositive(duration: Duration): Boolean = !duration.isZero && !duration.isNegative
    }
}
