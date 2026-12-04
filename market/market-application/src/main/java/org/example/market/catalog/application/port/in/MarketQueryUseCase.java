package org.example.market.catalog.application.port.in;

import org.example.market.catalog.domain.model.Market;

import java.util.List;

public interface MarketQueryUseCase {

    List<Market> getMarkets();
}
