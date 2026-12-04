package org.example.market.catalog.application.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.common.outbox.application.port.out.OutboxEventListPublishPort;
import org.example.common.outbox.exception.TemporaryOutboxPersistenceException;
import org.example.market.catalog.application.port.in.MarketCommandUseCase;
import org.example.market.catalog.application.port.out.MarketPersistencePort;
import org.example.market.catalog.application.service.command.ChangeMarketsCommand;
import org.example.market.catalog.application.exception.MarketPersistException;
import org.example.market.catalog.application.event.MarketCatalogChangedBroadcastEvent;
import org.example.market.catalog.application.event.MarketEventList;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class MarketCommandService implements MarketCommandUseCase {

    private final MarketPersistencePort marketPersistencePort;
    private final OutboxEventListPublishPort outboxEventListPublishPort;

    @Override
    @Transactional
    public void changeMarkets(ChangeMarketsCommand command) {
        if (command.isEmpty()) {
            return;
        }

        if (command.hasDeletes()) {
            marketPersistencePort.deleteMarketsByIds(command.deleteIds());
        }

        if (command.hasUpdates()) {
            marketPersistencePort.updateMarkets(command.updates());
        }

        if (command.hasCreates()) {
            marketPersistencePort.createMarkets(command.creates());
        }

        publishMarketChangedEvent();
    }

    private void publishMarketChangedEvent() {
        try {
            outboxEventListPublishPort.publish(
                MarketEventList.of(
                    MarketCatalogChangedBroadcastEvent.of()
                )
            );
        } catch (TemporaryOutboxPersistenceException e) {
            throw e;
        } catch (Exception e) {
            throw new MarketPersistException("failed to publish market changed event", e);
        }
    }
}
