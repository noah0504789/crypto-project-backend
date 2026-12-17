package org.example.common.dlq.adapter.out;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.example.common.dlq.application.port.out.DlqPersistencePort;
import org.example.common.dlq.domain.event.AbstractDlqEvent;
import org.example.common.dlq.domain.event.AbstractDlqEventList;
import org.example.common.dlq.exception.DlqPersistenceException;
import org.example.common.exception.DlqNotFoundException;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
@RequiredArgsConstructor
public class JpaDlqAdapter implements DlqPersistencePort {

    private final JpaDlqRepository jpaDlqRepository;
    private final ObjectMapper objectMapper;

    @Override
    public void saveAll(AbstractDlqEventList eventList) {
        String txId = eventList.getTxId();
        List<JpaDlq> dlqList = new ArrayList<>();
        for (AbstractDlqEvent event : eventList.getEventList()) {
            dlqList.add(JpaDlq.from(event, txId, serialize(event, txId)));
        }
        try {
            jpaDlqRepository.saveAll(dlqList);
        } catch (DataAccessException e) {
            throw DlqPersistenceExceptionTranslator.translate("failed to save dlq events. txId=" + txId, e);
        } catch (RuntimeException e) {
            throw new DlqPersistenceException("failed to save dlq events. txId=" + txId, e);
        }
    }

    @Override
    public void complete(String id) {
        JpaDlq dlq = jpaDlqRepository.findById(id)
                .orElseThrow(() -> new DlqNotFoundException(id));

        dlq.markCompleted();
        jpaDlqRepository.save(dlq);
    }

    @Override
    public void fail(String id, String errorMessage) {
        JpaDlq dlq = jpaDlqRepository.findById(id)
                .orElseThrow(() -> new DlqNotFoundException(id));

        dlq.markFailed(errorMessage);
        jpaDlqRepository.save(dlq);
    }

    private String serialize(AbstractDlqEvent event, String txId) {
        try {
            return objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException e) {
            throw new DlqPersistenceException("failed to serialize dlq events. txId=" + txId, e);
        }
    }
}
