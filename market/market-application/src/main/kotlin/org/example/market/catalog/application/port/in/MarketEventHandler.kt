package org.example.market.catalog.application.port.`in`

import org.example.market.catalog.application.event.MarketCatalogChangedBroadcastEvent

interface MarketEventHandler {
    fun handle(event: MarketCatalogChangedBroadcastEvent, txId: String)
}
