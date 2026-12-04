package org.example.market.catalog.application.port.in;

import org.example.market.catalog.application.service.command.ChangeMarketsCommand;

public interface MarketCommandUseCase {

    void changeMarkets(ChangeMarketsCommand command);
}
