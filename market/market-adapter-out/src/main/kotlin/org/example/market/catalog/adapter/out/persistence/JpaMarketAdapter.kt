package org.example.market.catalog.adapter.out.persistence

import org.example.market.catalog.application.port.out.MarketPersistencePort
import org.example.market.catalog.application.service.command.ChangeMarketsCommand.CreateMarketCommand
import org.example.market.catalog.application.service.command.ChangeMarketsCommand.UpdateMarketCommand
import org.example.market.catalog.domain.model.Market
import org.springframework.stereotype.Repository

@Repository
class JpaMarketAdapter(private val marketRepository: JpaMarketRepository) : MarketPersistencePort {

    override fun findAllEnabledOrderByIdAsc(): List<Market> =
        marketRepository.findAllByEnabledTrueOrderByIdAsc().map { it.toDomain() }

    override fun createMarkets(commands: List<CreateMarketCommand>) {
        val markets = commands.map {
            JpaMarket.create(it.marketCode, it.symbol, it.koreanName, it.englishName, it.enabled)
        }

        marketRepository.saveAll(markets)
    }

    override fun updateMarkets(commands: List<UpdateMarketCommand>) {
        val commandMap = commands.associateBy { it.id }
        check(commandMap.size == commands.size) { "Duplicate market id to update." }

        val jpaMarkets = marketRepository.findAllById(commandMap.keys)
        require(jpaMarkets.size == commandMap.size) { "Some markets to update were not found." }

        for (jpaMarket in jpaMarkets) {
            val command = commandMap.getValue(jpaMarket.id!!)
            jpaMarket.update(
                command.marketCode,
                command.symbol,
                command.koreanName,
                command.englishName,
                command.enabled,
            )
        }
    }

    override fun deleteMarketsByIds(marketIds: List<Long>) {
        marketRepository.deleteAllByIdInBatch(marketIds)
    }
}
