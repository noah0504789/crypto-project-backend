package org.example.common.outbox.adapter.out;

import lombok.RequiredArgsConstructor;
import org.example.common.outbox.application.port.out.ReadyOutbox;
import org.example.common.outbox.application.port.out.OutboxRelayStorePort;
import org.example.common.outbox.domain.OutboxDispatchType;
import org.example.common.outbox.domain.OutboxStatus;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

/**
 * MySQL Outbox 의 릴레이 접근. 재시도 대기는 마지막 실패 시각(updatedAt)으로 판단한다.
 * 상태 변경은 건마다 트랜잭션 하나로 커밋된다.
 */
@Component
@RequiredArgsConstructor
public class JpaOutboxRelayAdapter implements OutboxRelayStorePort {

    private final JpaOutboxRepository jpaOutboxRepository;

    @Override
    public List<ReadyOutbox> findReady(OutboxDispatchType type, int limit, Instant now, Duration retryDelay) {
        return jpaOutboxRepository.findReady(type, OutboxStatus.PENDING, retryCutoff(now, retryDelay), PageRequest.of(0, limit))
                .stream()
                .map(outbox -> new ReadyOutbox(outbox.toMessage(), outbox.getRetryCnt()))
                .toList();
    }

    @Override
    @Transactional("transactionManager")
    public boolean markPublished(ReadyOutbox outbox) {
        return jpaOutboxRepository.findById(outbox.message().id())
                .filter(row -> row.getStatus() == OutboxStatus.PENDING)
                .map(row -> {
                    row.markPublished();
                    jpaOutboxRepository.save(row);
                    return true;
                })
                .orElse(false);
    }

    @Override
    @Transactional("transactionManager")
    public boolean recordFailure(ReadyOutbox outbox, int maxAttempts, Instant retryAt) {
        return jpaOutboxRepository.findById(outbox.message().id())
                .map(row -> {
                    row.increaseRetryCnt();
                    boolean exhausted = row.isRetryExhausted(maxAttempts);
                    if (exhausted) {
                        row.markFailed();
                    }
                    jpaOutboxRepository.save(row);
                    return exhausted;
                })
                .orElse(false);
    }

    @Override
    public int requeueFailed(int limit) {
        List<JpaOutbox> failed = jpaOutboxRepository.findByStatusOrderByCreatedAtAsc(
                OutboxStatus.FAILED, PageRequest.of(0, limit)
        );
        failed.forEach(JpaOutbox::requeue);
        jpaOutboxRepository.saveAll(failed);
        return failed.size();
    }

    // Match the JVM time zone Hibernate uses for updatedAt.
    private static LocalDateTime retryCutoff(Instant now, Duration retryDelay) {
        return LocalDateTime.ofInstant(now, ZoneId.systemDefault()).minus(retryDelay);
    }
}
