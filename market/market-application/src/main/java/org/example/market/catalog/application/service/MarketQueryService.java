package org.example.market.catalog.application.service;

import lombok.RequiredArgsConstructor;
import org.example.common.jpa.annotation.ReadReplica;
import org.example.market.catalog.application.cache.MarketCacheNames;
import org.example.market.catalog.application.port.in.MarketQueryUseCase;
import org.example.market.catalog.application.port.out.MarketPersistencePort;
import org.example.market.catalog.domain.model.Market;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class MarketQueryService implements MarketQueryUseCase {

    private final MarketPersistencePort marketPersistencePort;

    @Override
    @ReadReplica
    @Cacheable(cacheNames = MarketCacheNames.MARKETS, key = "'enabled'")
    public List<Market> getMarkets() {
        return marketPersistencePort.findAllEnabledOrderByIdAsc();
    }
}
