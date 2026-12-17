package org.example.common.outbox.adapter.out;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.example.common.outbox.application.port.out.OutboxPersistencePort;
import org.example.common.outbox.domain.event.AbstractOutboxEvent;
import org.example.common.outbox.domain.event.AbstractOutboxEventList;
import org.example.common.outbox.exception.OutboxPersistenceException;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
@RequiredArgsConstructor
public class JpaOutboxAdapter implements OutboxPersistencePort {

    private final JpaOutboxRepository jpaOutboxRepository;
    private final ObjectMapper objectMapper;

    @Override
    public void saveAll(AbstractOutboxEventList eventList) {
        String txId = eventList.getTxId();
        List<JpaOutbox> outboxes = new ArrayList<>();
        for (AbstractOutboxEvent event : eventList.getEventList()) {
            outboxes.add(JpaOutbox.from(event, txId, serialize(event, txId)));
        }
        try {
            jpaOutboxRepository.saveAll(outboxes);
        } catch (DataAccessException e) {
            throw OutboxPersistenceExceptionTranslator.translate("failed to save outbox events. txId=" + txId, e);
        } catch (RuntimeException e) {
            throw new OutboxPersistenceException("failed to save outbox events. txId=" + txId, e);
        }
    }

    private String serialize(AbstractOutboxEvent event, String txId) {
        try {
            return objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException e) {
            throw new OutboxPersistenceException("failed to serialize outbox events. txId=" + txId, e);
        }
    }
}
