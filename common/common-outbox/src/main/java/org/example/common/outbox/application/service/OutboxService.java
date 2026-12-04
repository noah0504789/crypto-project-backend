package org.example.common.outbox.application.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.common.outbox.adapter.out.JpaOutbox;
import org.example.common.outbox.adapter.out.JpaOutboxRepository;
import org.example.common.outbox.application.port.out.EventPublisherPort;
import org.example.common.outbox.domain.OutboxDispatchType;
import org.example.common.outbox.domain.OutboxStatus;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.CompletableFuture;

@Slf4j
@Service
@RequiredArgsConstructor
public class OutboxService {

    private final JpaOutboxRepository jpaOutboxRepository;
    private final ObjectProvider<EventPublisherPort> outboxPublisherProvider;

    @Transactional("transactionManager")
    public void save(JpaOutbox outbox) {
        jpaOutboxRepository.save(outbox);
    }

    @Transactional("transactionManager")
    public void saveAll(List<JpaOutbox> outboxes) {
        jpaOutboxRepository.saveAll(outboxes);
    }

    @Transactional("transactionManager")
    public void publishPending(OutboxDispatchType dispatchType, int batchSize, int maxRetryCnt, Duration retryDelay) {
        EventPublisherPort publisher = outboxPublisherProvider.getObject();

        List<JpaOutbox> pendings = jpaOutboxRepository.findByDispatchTypeAndStatusOrderByCreatedAtAsc(
                dispatchType, OutboxStatus.PENDING, PageRequest.of(0, batchSize)
        );
        LocalDateTime retryCutoff = LocalDateTime.now().minus(retryDelay);
        List<PublishAttempt> attempts = new ArrayList<>();
        for (JpaOutbox outbox : pendings) {
            if (!isWaitingForRetry(outbox, retryCutoff)) {
                attempts.add(new PublishAttempt(outbox, submit(publisher, outbox)));
            }
        }

        for (PublishAttempt attempt : attempts) {
            try {
                attempt.acknowledgement().get();
                attempt.outbox().markPublished();
            } catch (ExecutionException e) {
                recordFailure(attempt.outbox(), e.getCause(), maxRetryCnt);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Outbox publishing interrupted", e);
            }
        }
    }

    private CompletableFuture<Void> submit(EventPublisherPort publisher, JpaOutbox outbox) {
        try {
            return publisher.publish(outbox);
        } catch (Exception e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    private boolean isWaitingForRetry(JpaOutbox outbox, LocalDateTime retryCutoff) {
        return outbox.getRetryCnt() != null && outbox.getRetryCnt() > 0
                && outbox.getUpdatedAt() != null && outbox.getUpdatedAt().isAfter(retryCutoff);
    }

    private void recordFailure(JpaOutbox outbox, Throwable failure, int maxRetryCnt) {
        outbox.increaseRetryCnt();
        if (outbox.isRetryExhausted(maxRetryCnt)) {
            outbox.markFailed();
        }

        log.error("[outbox] publish failed! id={}, txId={}, topic={}, retryCnt={}, error={}",
                outbox.getId(),
                outbox.getTransactionId(),
                outbox.getDestination(),
                outbox.getRetryCnt(),
                failure.getMessage()
        );
    }

    private record PublishAttempt(JpaOutbox outbox, CompletableFuture<Void> acknowledgement) {
    }
}
