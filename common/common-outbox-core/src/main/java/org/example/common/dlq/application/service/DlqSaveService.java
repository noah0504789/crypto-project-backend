package org.example.common.dlq.application.service;

import lombok.RequiredArgsConstructor;
import org.example.common.dlq.application.port.in.DlqSaveUseCase;
import org.example.common.dlq.application.port.out.DlqPersistencePort;
import org.example.common.dlq.domain.event.AbstractDlqEventList;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class DlqSaveService implements DlqSaveUseCase {

    private final DlqPersistencePort dlqPersistencePort;

    @Override
    public void saveAll(AbstractDlqEventList eventList) {
        dlqPersistencePort.saveAll(eventList);
    }
}
