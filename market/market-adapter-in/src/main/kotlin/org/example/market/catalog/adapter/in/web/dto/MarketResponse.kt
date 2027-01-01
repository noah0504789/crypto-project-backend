package org.example.market.catalog.adapter.`in`.web.dto

import org.example.market.catalog.domain.model.Market

data class MarketResponse(
    val id: Long,
    val marketCode: String,
    val symbol: String,
    val koreanName: String,
    val englishName: String,
) {

    companion object {

        fun from(market: Market): MarketResponse =
            MarketResponse(market.id, market.marketCode, market.symbol, market.koreanName, market.englishName)
    }
}
