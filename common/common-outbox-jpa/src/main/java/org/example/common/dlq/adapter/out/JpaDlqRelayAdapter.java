package org.example.common.dlq.adapter.out;

import lombok.RequiredArgsConstructor;
import org.example.common.dlq.application.port.out.DlqMessage;
import org.example.common.dlq.application.port.out.DlqRelayStorePort;
import org.example.common.dlq.domain.DlqStatus;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/** MySQL DLQ 의 릴레이 접근. */
@Component
@RequiredArgsConstructor
public class JpaDlqRelayAdapter implements DlqRelayStorePort {

    private final JpaDlqRepository jpaDlqRepository;

    @Override
    public List<DlqMessage> findReady(int limit, Instant now) {
        return jpaDlqRepository.findByStatusOrderByCreatedAtAsc(DlqStatus.PENDING, PageRequest.of(0, limit)).stream()
                .map(JpaDlq::toMessage)
                .toList();
    }

    @Override
    @Transactional("transactionManager")
    public boolean finish(DlqMessage message, boolean sent) {
        return jpaDlqRepository.findById(message.id())
                .filter(dlq -> dlq.getStatus() == DlqStatus.PENDING)
                .map(dlq -> {
                    if (sent) {
                        dlq.markPublished();
                    } else {
                        dlq.markPublishFailed();
                    }
                    jpaDlqRepository.save(dlq);
                    return true;
                })
                .orElse(false);
    }
}
