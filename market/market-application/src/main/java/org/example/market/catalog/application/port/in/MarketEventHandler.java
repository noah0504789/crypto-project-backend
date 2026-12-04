package org.example.market.catalog.application.port.in;

import org.example.market.catalog.application.event.MarketCatalogChangedBroadcastEvent;

public interface MarketEventHandler {

    void handle(MarketCatalogChangedBroadcastEvent event, String txId);
}
