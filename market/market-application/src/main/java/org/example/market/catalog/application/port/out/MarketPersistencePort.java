package org.example.market.catalog.application.port.out;

import org.example.market.catalog.application.service.command.ChangeMarketsCommand;
import org.example.market.catalog.domain.model.Market;

import java.util.List;

public interface MarketPersistencePort {

    List<Market> findAllEnabledOrderByIdAsc();

    void createMarkets(List<ChangeMarketsCommand.CreateMarketCommand> commands);

    void updateMarkets(List<ChangeMarketsCommand.UpdateMarketCommand> commands);

    void deleteMarketsByIds(List<Long> marketIds);
}
