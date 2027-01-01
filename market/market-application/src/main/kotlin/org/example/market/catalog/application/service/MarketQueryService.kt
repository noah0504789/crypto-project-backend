package org.example.market.catalog.application.service

import org.example.common.tx.ReadReplica
import org.example.market.catalog.application.cache.MarketCacheNames
import org.example.market.catalog.application.port.`in`.MarketQueryUseCase
import org.example.market.catalog.application.port.out.MarketPersistencePort
import org.example.market.catalog.domain.model.Market
import org.springframework.cache.annotation.Cacheable
import org.springframework.stereotype.Service

@Service
class MarketQueryService(private val marketPersistencePort: MarketPersistencePort) : MarketQueryUseCase {

    @ReadReplica
    @Cacheable(cacheNames = [MarketCacheNames.MARKETS], key = "'enabled'")
    override fun getMarkets(): List<Market> = marketPersistencePort.findAllEnabledOrderByIdAsc()
}
