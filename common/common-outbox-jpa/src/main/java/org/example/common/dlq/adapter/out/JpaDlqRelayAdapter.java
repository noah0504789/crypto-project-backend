package org.example.common.dlq.adapter.out;

import lombok.RequiredArgsConstructor;
import org.example.common.dlq.application.port.out.DlqLease;
import org.example.common.dlq.application.port.out.DlqRelayStorePort;
import org.example.common.dlq.domain.DlqStatus;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import java.time.Instant;

/** MySQL DLQ 의 릴레이 접근. 선점 컬럼이 없어 단일 폴러를 전제로 한다. */
@Component
@RequiredArgsConstructor
public class JpaDlqRelayAdapter implements DlqRelayStorePort {

    private final JpaDlqRepository jpaDlqRepository;

    @Override
    public DlqLease claim(Instant now, Instant leaseUntil) {
        return jpaDlqRepository.findByStatusOrderByCreatedAtAsc(DlqStatus.PENDING, PageRequest.of(0, 1)).stream()
                .findFirst()
                .map(dlq -> new DlqLease(dlq.toMessage(), null))
                .orElse(null);
    }

    @Override
    public boolean finish(DlqLease lease, boolean sent) {
        return jpaDlqRepository.findById(lease.message().id())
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
