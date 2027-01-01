package org.example.market.catalog.application.service

import org.example.market.catalog.application.cache.MarketCacheNames
import org.example.market.catalog.application.event.MarketCatalogChangedBroadcastEvent
import org.example.market.catalog.application.port.`in`.MarketEventHandler
import org.slf4j.LoggerFactory
import org.springframework.cache.annotation.CacheEvict
import org.springframework.stereotype.Component

@Component
class MarketEventService : MarketEventHandler {

    @CacheEvict(cacheNames = [MarketCacheNames.MARKETS], key = "'enabled'")
    override fun handle(event: MarketCatalogChangedBroadcastEvent, txId: String) {
        log.info(
            "[market-cache] enabled markets cache evicted. event={}, txId={}",
            event.javaClass.simpleName,
            txId,
        )
    }

    private companion object {
        private val log = LoggerFactory.getLogger(MarketEventService::class.java)
    }
}
