package org.example.common.outbox.adapter.out;

import lombok.RequiredArgsConstructor;
import org.example.common.outbox.application.port.out.OutboxLease;
import org.example.common.outbox.application.port.out.OutboxRelayStorePort;
import org.example.common.outbox.application.port.out.OutboxStream;
import org.example.common.outbox.domain.OutboxDispatchType;
import org.example.common.outbox.domain.OutboxStatus;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * MySQL Outbox 의 릴레이 접근. 선점 컬럼이 없어 단일 폴러를 전제로 하고, 재시도 대기는 마지막 실패 시각(updatedAt)으로 판단한다.
 * 상태 변경은 건마다 Repository 호출 하나로 커밋된다.
 */
@Component
@RequiredArgsConstructor
public class JpaOutboxRelayAdapter implements OutboxRelayStorePort {

    private final JpaOutboxRepository jpaOutboxRepository;

    @Override
    public List<OutboxStream> readyStreams(OutboxDispatchType type, int limit, Instant now, Duration retryDelay) {
        List<JpaOutbox> pendings = jpaOutboxRepository.findByDispatchTypeAndStatusOrderByCreatedAtAscIdAsc(
                type, OutboxStatus.PENDING, PageRequest.of(0, limit)
        );
        Map<OutboxStream, JpaOutbox> heads = new LinkedHashMap<>();
        for (JpaOutbox outbox : pendings) {
            heads.putIfAbsent(streamOf(outbox), outbox);
        }
        LocalDateTime retryCutoff = retryCutoff(now, retryDelay);
        List<OutboxStream> ready = new ArrayList<>();
        heads.forEach((stream, head) -> {
            if (!isWaitingForRetry(head, retryCutoff)) {
                ready.add(stream);
            }
        });
        return ready;
    }

    @Override
    public OutboxLease claim(OutboxDispatchType type, OutboxStream stream, Instant now, Instant leaseUntil, Duration retryDelay) {
        return jpaOutboxRepository.findFirstByDispatchTypeAndStatusAndAggregateTypeAndPartitionKeyOrderByCreatedAtAscIdAsc(
                        type, OutboxStatus.PENDING, stream.destination(), stream.partitionKey())
                .filter(head -> !isWaitingForRetry(head, retryCutoff(now, retryDelay)))
                .map(head -> new OutboxLease(head.toMessage(), stream, null, head.getRetryCnt() == null ? 0 : head.getRetryCnt()))
                .orElse(null);
    }

    @Override
    public boolean markPublished(OutboxLease lease) {
        return jpaOutboxRepository.findById(lease.message().id())
                .filter(row -> row.getStatus() == OutboxStatus.PENDING)
                .map(row -> {
                    row.markPublished();
                    jpaOutboxRepository.save(row);
                    return true;
                })
                .orElse(false);
    }

    @Override
    public void recordFailure(OutboxLease lease, int maxAttempts, Instant retryAt) {
        jpaOutboxRepository.findById(lease.message().id()).ifPresent(row -> {
            row.increaseRetryCnt();
            if (row.isRetryExhausted(maxAttempts)) {
                row.markFailed();
            }
            jpaOutboxRepository.save(row);
        });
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

    private static OutboxStream streamOf(JpaOutbox outbox) {
        return new OutboxStream(outbox.getDestination(), outbox.getPartitionKey());
    }

    // Match the JVM time zone Hibernate uses for updatedAt.
    private static LocalDateTime retryCutoff(Instant now, Duration retryDelay) {
        return LocalDateTime.ofInstant(now, ZoneId.systemDefault()).minus(retryDelay);
    }

    private static boolean isWaitingForRetry(JpaOutbox outbox, LocalDateTime retryCutoff) {
        return outbox.getRetryCnt() != null && outbox.getRetryCnt() > 0
                && outbox.getUpdatedAt() != null && outbox.getUpdatedAt().isAfter(retryCutoff);
    }
}
