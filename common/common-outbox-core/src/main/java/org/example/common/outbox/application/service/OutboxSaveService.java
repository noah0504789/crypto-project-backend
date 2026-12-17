package org.example.common.outbox.application.service;

import lombok.RequiredArgsConstructor;
import org.example.common.outbox.application.port.in.OutboxSaveUseCase;
import org.example.common.outbox.application.port.out.OutboxPersistencePort;
import org.example.common.outbox.domain.event.AbstractOutboxEventList;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class OutboxSaveService implements OutboxSaveUseCase {

    private final OutboxPersistencePort outboxPersistencePort;

    @Override
    public void saveAll(AbstractOutboxEventList eventList) {
        outboxPersistencePort.saveAll(eventList);
    }
}
