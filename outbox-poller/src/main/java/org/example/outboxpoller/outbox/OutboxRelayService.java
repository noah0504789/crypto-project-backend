package org.example.outboxpoller.outbox;

import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.example.common.dlq.application.port.out.DlqLease;
import org.example.common.outbox.application.port.in.OutboxRelayUseCase;
import org.example.common.outbox.application.port.out.EventPublisherPort;
import org.example.common.outbox.application.port.out.OutboxLease;
import org.example.common.outbox.application.port.out.OutboxStream;
import org.example.common.outbox.domain.OutboxDispatchType;
import org.example.common.outbox.util.OrderedOutboxPublishHelper;
import org.example.common.time.Clock;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.function.Consumer;

/** 저장소(MySQL·서비스별 MongoDB)의 미발행 Outbox·DLQ 를 Kafka 로 보낸다. 저장소 접근은 포트로만 한다. */
@Slf4j
@Service
public class OutboxRelayService implements OutboxRelayUseCase {

    private static final Duration LEASE = Duration.ofMinutes(5);

    private final List<OutboxRelayStore> stores;
    private final EventPublisherPort publisher;
    private final MeterRegistry metrics;
    private final Clock clock;

    public OutboxRelayService(OutboxRelayStores stores, EventPublisherPort publisher, MeterRegistry metrics, Clock clock) {
        this.stores = stores.all();
        this.publisher = publisher;
        this.metrics = metrics;
        this.clock = clock;
    }

    @Override
    public void publishPending(OutboxDispatchType type, int batchSize, int maxRetryCnt, Duration retryDelay) {
        forEachStore(store -> {
            List<OutboxStream> streams = store.outbox().readyStreams(type, batchSize, clock.now(), retryDelay);
            OrderedOutboxPublishHelper.publish(publisher, streams, batchSize,
                    stream -> {
                        Instant now = clock.now();
                        return store.outbox().claim(type, stream, now, now.plus(LEASE), retryDelay);
                    },
                    OutboxLease::message,
                    lease -> {
                        boolean recorded = store.outbox().markPublished(lease);
                        count(store.name(), type, recorded ? "published" : "lost_lease");
                        return recorded;
                    },
                    (lease, error) -> {
                        count(store.name(), type, lease.attempts() + 1 >= maxRetryCnt ? "failed" : "retry");
                        log.warn("[outbox] publish failed. store={}, id={}, txId={}, topic={}, attempts={}",
                                store.name(), lease.message().id(), lease.message().transactionId(),
                                lease.message().destination(), lease.attempts() + 1, error);
                        store.outbox().recordFailure(lease, maxRetryCnt, clock.now().plus(retryDelay));
                    });
        });
    }

    @Override
    public void publishDlq(int batchSize) {
        forEachStore(store -> {
            for (int i = 0; i < batchSize; i++) {
                Instant now = clock.now();
                DlqLease lease = store.deadLetters().claim(now, now.plus(LEASE));
                if (lease == null) {
                    return;
                }
                boolean sent = true;
                try {
                    publisher.publish(lease.message()).toCompletableFuture().join();
                } catch (RuntimeException e) {
                    sent = false;
                    log.warn("[dlq] publish failed. store={}, dlqId={}, txId={}",
                            store.name(), lease.message().id(), lease.message().transactionId(), e);
                }
                store.deadLetters().finish(lease, sent);
            }
        });
    }

    @Override
    public int requeueFailed(int batchSize) {
        int[] requeued = {0};
        forEachStore(store -> requeued[0] += store.outbox().requeueFailed(batchSize));
        return requeued[0];
    }

    // 저장소마다 오류를 따로 잡아 한 저장소 장애가 다른 저장소 발행을 막지 않게 한다.
    private void forEachStore(Consumer<OutboxRelayStore> work) {
        for (OutboxRelayStore store : stores) {
            try {
                work.accept(store);
            } catch (RuntimeException e) {
                metrics.counter("outbox.relay.poll.errors", "store", store.name()).increment();
                log.error("[outbox] relay poll failed. store={}", store.name(), e);
            }
        }
    }

    private void count(String store, OutboxDispatchType type, String outcome) {
        metrics.counter("outbox.relay.delivery", "store", store, "dispatch", type.name(), "result", outcome)
                .increment();
    }
}
