package org.example.marketdetection.application.port.`in`

import org.example.marketdetection.application.dto.PricePoint
import org.example.marketdetection.contract.event.PriceAlertDetectedEvent

interface PriceAlertDetectUseCase {

    fun detect(code: String, pricePoint: PricePoint, recentPoints: List<PricePoint>): List<PriceAlertDetectedEvent>

    fun isStale(staleCheckMs: Long): Boolean
}
