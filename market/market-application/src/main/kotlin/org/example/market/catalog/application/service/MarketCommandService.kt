package org.example.market.catalog.application.service

import org.example.common.outbox.application.port.out.OutboxEventListPublishPort
import org.example.common.outbox.exception.TemporaryOutboxPersistenceException
import org.example.market.catalog.application.event.MarketCatalogChangedBroadcastEvent
import org.example.market.catalog.application.event.MarketEventList
import org.example.market.catalog.application.exception.MarketPersistException
import org.example.market.catalog.application.port.`in`.MarketCommandUseCase
import org.example.market.catalog.application.port.out.MarketPersistencePort
import org.example.market.catalog.application.service.command.ChangeMarketsCommand
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class MarketCommandService(
    private val marketPersistencePort: MarketPersistencePort,
    private val outboxEventListPublishPort: OutboxEventListPublishPort,
) : MarketCommandUseCase {

    @Transactional
    override fun changeMarkets(command: ChangeMarketsCommand) {
        if (command.isEmpty()) return

        if (command.hasDeletes()) marketPersistencePort.deleteMarketsByIds(command.deleteIds())
        if (command.hasUpdates()) marketPersistencePort.updateMarkets(command.updates)
        if (command.hasCreates()) marketPersistencePort.createMarkets(command.creates)

        publishMarketChangedEvent()
    }

    private fun publishMarketChangedEvent() {
        try {
            outboxEventListPublishPort.publish(MarketEventList.of(MarketCatalogChangedBroadcastEvent.of()))
        } catch (e: TemporaryOutboxPersistenceException) {
            throw e
        } catch (e: Exception) {
            throw MarketPersistException("failed to publish market changed event", e)
        }
    }
}
