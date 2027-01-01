package org.example.marketdetection.application.service

import java.time.Duration
import org.assertj.core.api.Assertions.assertThat
import org.example.common.time.Clock
import org.example.marketdetection.application.dto.PricePoint
import org.example.marketdetection.application.properties.PriceAlertDetectionProperties
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.BDDMockito.given
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension

@ExtendWith(MockitoExtension::class)
class PriceAlertDetectionServiceUnitTest {

    @Mock
    private lateinit var clock: Clock

    private lateinit var sut: PriceAlertDetectionService

    @BeforeEach
    fun setUp() {
        val properties = PriceAlertDetectionProperties(
            windowMinutes = 3,
            maxEventAge = Duration.ofSeconds(10),
            store = PriceAlertDetectionProperties.Store(
                name = "upbit-ticker-store",
                retention = Duration.ofMinutes(3),
                windowSize = Duration.ofMinutes(3),
            ),
        )

        sut = PriceAlertDetectionService(properties, clock)
    }

    @Test
    @DisplayName("허용 시간이 지난 표본은 stale 로 본다")
    fun isStale_whenSampleIsTooOld() {
        // given
        given(clock.nowMs()).willReturn(20_000L)

        // when & then
        assertThat(sut.isStale(5_000L)).isTrue()
        assertThat(sut.isStale(15_000L)).isFalse()
    }

    @Test
    @DisplayName("임계를 넘으면 임계마다 탐지 이벤트를 만든다")
    fun detect_createsEventPerMatchedThreshold() {
        // given
        val pricePoint = PricePoint(price = 110.0, timestamp = 3_000L)
        val recentPoints = listOf(PricePoint(price = 100.0, timestamp = 1_000L))

        // when
        val events = sut.detect(CODE, pricePoint, recentPoints)

        // then
        assertThat(events.map { it.threshold })
            .containsExactlyInAnyOrder("PERCENT_3", "PERCENT_5", "PERCENT_7")

        assertThat(events).allSatisfy { event ->
            assertThat(event.code).isEqualTo(CODE)
            assertThat(event.price).isEqualTo(110.0)
            assertThat(event.avgPrice).isEqualTo(100.0)
            assertThat(event.occurredAtMs).isEqualTo(3_000L)
            assertThat(event.avgInterval).isEqualTo(3)
        }
    }

    private companion object {
        private const val CODE = "KRW-BTC"
    }
}
