package org.example.marketdetection.application.service

import org.example.common.enums.PriceAlertChangeRateThreshold
import org.example.common.time.Clock
import org.example.marketdetection.application.dto.PriceChange
import org.example.marketdetection.application.dto.PricePoint
import org.example.marketdetection.application.port.`in`.PriceAlertDetectUseCase
import org.example.marketdetection.application.properties.PriceAlertDetectionProperties
import org.example.marketdetection.contract.event.PriceAlertDetectedEvent
import org.springframework.stereotype.Service

@Service
class PriceAlertDetectionService(
    private val properties: PriceAlertDetectionProperties,
    private val clock: Clock,
) : PriceAlertDetectUseCase {

    override fun detect(code: String, pricePoint: PricePoint, recentPoints: List<PricePoint>): List<PriceAlertDetectedEvent> {
        val price = pricePoint.price ?: error("PricePoint.price is required for price alert detection")
        val priceChange = PriceChange.of(price, recentPoints)

        return priceChange.matchedThresholds().map { threshold -> toEvent(code, pricePoint, priceChange, threshold) }
    }

    override fun isStale(staleCheckMs: Long): Boolean = clock.nowMs() - staleCheckMs > properties.maxEventAge.toMillis()

    private fun toEvent(
        code: String,
        pricePoint: PricePoint,
        priceChange: PriceChange,
        threshold: PriceAlertChangeRateThreshold,
    ): PriceAlertDetectedEvent =
        PriceAlertDetectedEvent.builder()
            .code(code)
            .price(priceChange.currentPrice)
            .occurredAtMs(pricePoint.timestamp)
            .avgInterval(properties.windowMinutes)
            .avgPrice(priceChange.averagePrice)
            .changeRate(priceChange.changeRate)
            .threshold(threshold.name)
            .build()
}
