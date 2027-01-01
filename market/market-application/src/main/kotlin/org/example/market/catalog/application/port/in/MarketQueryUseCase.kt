package org.example.market.catalog.application.port.`in`

import org.example.market.catalog.domain.model.Market

interface MarketQueryUseCase {
    fun getMarkets(): List<Market>
}
