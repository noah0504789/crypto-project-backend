package org.example.marketdetection.application.dto

import org.example.common.enums.PriceAlertChangeRateThreshold

/**
 * 단기 이동평균 대비 변동률과 임계 매칭. 저장소·메시징을 모르는 순수 계산이다.
 */
data class PriceChange(val currentPrice: Double, val averagePrice: Double, val changeRate: Double) {

    val matchedThresholds: List<PriceAlertChangeRateThreshold>
        get() = PriceAlertChangeRateThreshold.matchedBy(changeRate)

    companion object {

        fun of(currentPrice: Double, points: List<PricePoint>): PriceChange {
            val averagePrice = averageOf(points) ?: currentPrice

            return PriceChange(currentPrice, averagePrice, changeRateOf(currentPrice, averagePrice))
        }

        private fun averageOf(points: List<PricePoint>): Double? =
            points.mapNotNull { it.price }.takeIf { it.isNotEmpty() }?.average()

        private fun changeRateOf(currentPrice: Double, averagePrice: Double): Double =
            if (averagePrice == 0.0) 0.0 else (currentPrice - averagePrice) / averagePrice
    }
}
