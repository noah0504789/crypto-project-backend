package org.example.market.catalog.application.port.out

import org.example.market.catalog.application.service.command.ChangeMarketsCommand.CreateMarketCommand
import org.example.market.catalog.application.service.command.ChangeMarketsCommand.UpdateMarketCommand
import org.example.market.catalog.domain.model.Market

interface MarketPersistencePort {

    fun findAllEnabledOrderByIdAsc(): List<Market>

    fun createMarkets(commands: List<CreateMarketCommand>)

    fun updateMarkets(commands: List<UpdateMarketCommand>)

    fun deleteMarketsByIds(marketIds: List<Long>)
}
