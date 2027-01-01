package org.example.market.catalog.domain.model

import java.time.LocalDateTime

class Market private constructor(
    val id: Long,
    val marketCode: String,
    val symbol: String,
    val koreanName: String,
    val englishName: String,
    val isEnabled: Boolean,
    val createdAt: LocalDateTime?,
    val updatedAt: LocalDateTime?,
) {

    companion object {

        @JvmStatic
        fun rehydrate(
            id: Long,
            marketCode: String,
            symbol: String,
            koreanName: String,
            englishName: String,
            enabled: Boolean,
            createdAt: LocalDateTime?,
            updatedAt: LocalDateTime?,
        ): Market = Market(id, marketCode, symbol, koreanName, englishName, enabled, createdAt, updatedAt)
    }
}
