package org.example.common.dlq.application.service;

import lombok.RequiredArgsConstructor;
import org.example.common.dlq.application.port.in.DlqRecordUseCase;
import org.example.common.dlq.application.port.out.DlqPersistencePort;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class DlqRecordService implements DlqRecordUseCase {

    private final DlqPersistencePort dlqPersistencePort;

    @Override
    public void complete(String id) {
        dlqPersistencePort.complete(id);
    }

    @Override
    public void fail(String id, String errorMessage) {
        dlqPersistencePort.fail(id, errorMessage);
    }
}
