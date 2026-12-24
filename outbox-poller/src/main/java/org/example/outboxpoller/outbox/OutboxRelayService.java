package org.example.outboxpoller.outbox;

import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.example.common.dlq.application.port.out.DlqLease;
import org.example.common.outbox.application.port.in.OutboxRelayUseCase;
import org.example.common.outbox.application.port.out.EventPublisherPort;
import org.example.common.outbox.application.port.out.OutboxLease;
import org.example.common.outbox.application.port.out.OutboxStream;
import org.example.common.outbox.domain.OutboxDispatchType;
import org.example.common.time.Clock;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Scheduler;
import reactor.core.scheduler.Schedulers;

import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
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
    private final Map<OutboxDispatchType, Scheduler> storageSchedulers = new EnumMap<>(OutboxDispatchType.class);

    public OutboxRelayService(OutboxRelayStores stores, EventPublisherPort publisher, MeterRegistry metrics, Clock clock) {
        this.stores = stores.all();
        this.publisher = publisher;
        this.metrics = metrics;
        this.clock = clock;
        // 저장소는 타입마다 스레드 하나에서만 만지고, GENERAL 과 BROADCAST 는 서로 기다리지 않는다.
        for (OutboxDispatchType type : OutboxDispatchType.values()) {
            storageSchedulers.put(type, Schedulers.newSingle("outbox-relay-" + type.name().toLowerCase(), true));
        }
    }

    @Override
    public void publishPending(OutboxDispatchType type, int batchSize, int maxRetryCnt, Duration retryDelay) {
        forEachStore(store -> {
            Scheduler storage = storageSchedulers.get(type);
            Run run = new Run(store, type, batchSize, maxRetryCnt, retryDelay, storage, new AtomicInteger());
            Mono.fromCallable(() -> store.outbox().readyStreams(type, batchSize, clock.now(), retryDelay))
                    .flatMapMany(Flux::fromIterable)
                    .flatMap(stream -> publishStream(run, stream), batchSize)
                    .subscribeOn(storage)
                    .blockLast();
        });
    }

    @PreDestroy
    public void close() {
        storageSchedulers.values().forEach(Scheduler::dispose);
    }

    // 한 키는 앞 건의 완료 표시가 끝나야 다음 건을 잡는다.
    private Mono<Void> publishStream(Run run, OutboxStream stream) {
        return Mono.defer(() -> publishHead(run, stream))
                .repeat()
                .takeWhile(Boolean::booleanValue)
                .then();
    }

    private Mono<Boolean> publishHead(Run run, OutboxStream stream) {
        if (run.submitted().get() == run.batchSize()) {
            return Mono.just(false);
        }
        Instant now = clock.now();
        OutboxLease lease = run.store().outbox().claim(run.type(), stream, now, now.plus(LEASE), run.retryDelay());
        if (lease == null) {
            return Mono.just(false);
        }
        run.submitted().incrementAndGet();
        return Mono.fromCompletionStage(() -> publisher.publish(lease.message()))
                .publishOn(run.storage())
                .thenReturn(true)
                .onErrorResume(error -> !isShutdownRejection(run, error), error -> {
                    recordFailure(run, lease, error);
                    return Mono.just(false);
                })
                .map(sent -> sent && markPublished(run, lease));
    }

    // 종료로 정리된 스케줄러가 ACK를 넘겨받지 못한 경우다. 전송 실패가 아니므로 행을 PENDING 으로 둔다.
    private static boolean isShutdownRejection(Run run, Throwable error) {
        return error instanceof RejectedExecutionException && run.storage().isDisposed();
    }

    private boolean markPublished(Run run, OutboxLease lease) {
        boolean recorded = run.store().outbox().markPublished(lease);
        count(run.store().name(), run.type(), recorded ? "published" : "lost_lease");
        return recorded;
    }

    private void recordFailure(Run run, OutboxLease lease, Throwable error) {
        OutboxRelayStore store = run.store();
        count(store.name(), run.type(), lease.attempts() + 1 >= run.maxRetryCnt() ? "failed" : "retry");
        log.warn("[outbox] publish failed. store={}, id={}, txId={}, topic={}, attempts={}",
                store.name(), lease.message().id(), lease.message().transactionId(),
                lease.message().destination(), lease.attempts() + 1, error);
        store.outbox().recordFailure(lease, run.maxRetryCnt(), clock.now().plus(run.retryDelay()));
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

    private record Run(OutboxRelayStore store, OutboxDispatchType type, int batchSize, int maxRetryCnt,
                       Duration retryDelay, Scheduler storage, AtomicInteger submitted) {
    }
}
