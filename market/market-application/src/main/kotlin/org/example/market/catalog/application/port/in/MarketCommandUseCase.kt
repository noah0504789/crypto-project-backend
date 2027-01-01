package org.example.market.catalog.application.port.`in`

import org.example.market.catalog.application.service.command.ChangeMarketsCommand

interface MarketCommandUseCase {
    fun changeMarkets(command: ChangeMarketsCommand)
}
