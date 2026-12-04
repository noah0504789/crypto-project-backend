package org.example.common.outbox.application.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.common.outbox.adapter.out.JpaOutbox;
import org.example.common.outbox.adapter.out.JpaOutboxRepository;
import org.example.common.outbox.application.port.out.EventPublisherPort;
import org.example.common.outbox.domain.OutboxDispatchType;
import org.example.common.outbox.domain.OutboxStatus;
import org.example.common.time.Clock;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;

@Slf4j
@Service
@RequiredArgsConstructor
public class OutboxService {

    private final JpaOutboxRepository jpaOutboxRepository;
    private final ObjectProvider<EventPublisherPort> outboxPublisherProvider;
    private final Clock clock;

    @Transactional("transactionManager")
    public void save(JpaOutbox outbox) {
        jpaOutboxRepository.save(outbox);
    }

    @Transactional("transactionManager")
    public void saveAll(List<JpaOutbox> outboxes) {
        jpaOutboxRepository.saveAll(outboxes);
    }

    @Transactional("transactionManager")
    public int requeueFailed(int batchSize) {
        List<JpaOutbox> failed = jpaOutboxRepository.findByStatusOrderByCreatedAtAsc(
                OutboxStatus.FAILED, PageRequest.of(0, batchSize)
        );
        failed.forEach(JpaOutbox::requeue);
        return failed.size();
    }

    @Transactional("transactionManager")
    public void publishPending(OutboxDispatchType dispatchType, int batchSize, int maxRetryCnt, Duration retryDelay) {
        EventPublisherPort publisher = outboxPublisherProvider.getObject();

        List<JpaOutbox> pendings = jpaOutboxRepository.findByDispatchTypeAndStatusOrderByCreatedAtAscIdAsc(
                dispatchType, OutboxStatus.PENDING, PageRequest.of(0, batchSize)
        );
        Map<PublishKey, Queue<JpaOutbox>> byKey = new LinkedHashMap<>();

        for (JpaOutbox outbox : pendings) {
            PublishKey key = new PublishKey(outbox.getDestination(), outbox.getPartitionKey());
            byKey.computeIfAbsent(key, ignored -> new ArrayDeque<>()).add(outbox);
        }

        // Match the JVM time zone Hibernate uses for updatedAt.
        LocalDateTime retryCutoff = LocalDateTime.ofInstant(clock.now(), ZoneId.systemDefault()).minus(retryDelay);
        BlockingQueue<PublishResult> completed = new LinkedBlockingQueue<>();
        int inFlight = 0;
        for (Queue<JpaOutbox> ordered : byKey.values()) {
            if (submitNext(publisher, ordered, retryCutoff, completed)) {
                inFlight++;
            }
        }

        while (inFlight > 0) {
            PublishResult result = awaitResult(completed);
            inFlight--;

            JpaOutbox outbox = result.outbox();
            if (result.failure() == null) {
                outbox.markPublished();
                if (submitNext(publisher, result.remaining(), retryCutoff, completed)) {
                    inFlight++;
                }
            } else {
                recordFailure(outbox, result.failure(), maxRetryCnt);
            }
        }
    }

    private boolean submitNext(EventPublisherPort publisher, Queue<JpaOutbox> ordered, LocalDateTime retryCutoff,
                               BlockingQueue<PublishResult> completed) {
        JpaOutbox outbox = ordered.peek();
        if (outbox == null || isWaitingForRetry(outbox, retryCutoff)) {
            return false;
        }
        ordered.remove();

        CompletionStage<Void> send;
        try {
            send = publisher.publish(outbox);
        } catch (Exception e) {
            send = CompletableFuture.failedFuture(e);
        }
        send.whenComplete((ignored, failure) -> completed.add(new PublishResult(outbox, ordered, failure)));
        return true;
    }

    private boolean isWaitingForRetry(JpaOutbox outbox, LocalDateTime retryCutoff) {
        return outbox.getRetryCnt() != null && outbox.getRetryCnt() > 0
                && outbox.getUpdatedAt() != null && outbox.getUpdatedAt().isAfter(retryCutoff);
    }

    private PublishResult awaitResult(BlockingQueue<PublishResult> completed) {
        try {
            return completed.take();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Outbox publishing interrupted", e);
        }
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

    private record PublishKey(String destination, String partitionKey) {
    }

    private record PublishResult(JpaOutbox outbox, Queue<JpaOutbox> remaining, Throwable failure) {
    }
}
