package org.example.outboxpoller.outbox;

import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.example.common.dlq.application.port.out.DlqMessage;
import org.example.common.outbox.application.port.in.OutboxRelayUseCase;
import org.example.common.outbox.application.port.out.EventPublisherPort;
import org.example.common.outbox.application.port.out.ReadyOutbox;
import org.example.common.outbox.domain.OutboxDispatchType;
import org.example.common.time.Clock;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Scheduler;
import reactor.core.scheduler.Schedulers;

import java.time.Duration;
import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/** 저장소(MySQL·서비스별 MongoDB)의 미발행 Outbox·DLQ 를 Kafka 로 보낸다. 저장소 접근은 포트로만 한다. */
@Slf4j
@Service
public class OutboxRelayService implements OutboxRelayUseCase {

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
            Run run = new Run(store, type, maxRetryCnt, retryDelay, storage);
            Mono.fromCallable(() -> store.outbox().findReady(type, batchSize, clock.now(), retryDelay))
                    .flatMapIterable(OutboxRelayService::groupByStream)
                    .flatMap(stream -> publishStream(run, stream), batchSize)
                    .subscribeOn(storage)
                    .blockLast();
        });
    }

    @PreDestroy
    public void close() {
        storageSchedulers.values().forEach(Scheduler::dispose);
    }

    private static Collection<List<ReadyOutbox>> groupByStream(List<ReadyOutbox> ready) {
        return ready.stream()
                .collect(Collectors.groupingBy(ReadyOutbox::stream, LinkedHashMap::new, Collectors.toList()))
                .values();
    }

    // 한 키는 앞 건의 완료 표시가 끝나야 다음 건을 보내고, 실패하면 나머지를 다음 차례로 넘긴다.
    private Mono<Void> publishStream(Run run, List<ReadyOutbox> stream) {
        return Flux.fromIterable(stream)
                .concatMap(outbox -> publish(run, outbox))
                .takeWhile(Boolean::booleanValue)
                .then();
    }

    private Mono<Boolean> publish(Run run, ReadyOutbox outbox) {
        return Mono.fromCompletionStage(() -> publisher.publish(outbox.message()))
                .publishOn(run.storage())
                .thenReturn(true)
                .onErrorResume(error -> !isShutdownRejection(run, error), error -> {
                    recordFailure(run, outbox, error);
                    return Mono.just(false);
                })
                .map(sent -> sent && markPublished(run, outbox));
    }

    // 종료로 정리된 스케줄러가 ACK를 넘겨받지 못한 경우다. 전송 실패가 아니므로 행을 PENDING 으로 둔다.
    private static boolean isShutdownRejection(Run run, Throwable error) {
        return error instanceof RejectedExecutionException && run.storage().isDisposed();
    }

    private boolean markPublished(Run run, ReadyOutbox outbox) {
        boolean recorded = run.store().outbox().markPublished(outbox);
        count(run.store().name(), run.type(), recorded ? "published" : "lost_lease");
        return recorded;
    }

    private void recordFailure(Run run, ReadyOutbox outbox, Throwable error) {
        OutboxRelayStore store = run.store();
        int attempts = outbox.attempts() + 1;
        log.warn("[outbox] publish failed. store={}, id={}, txId={}, topic={}, attempts={}",
                store.name(), outbox.message().id(), outbox.message().transactionId(),
                outbox.message().destination(), attempts, error);
        boolean gaveUp = store.outbox().recordFailure(outbox, run.maxRetryCnt(), clock.now().plus(run.retryDelay()));
        count(store.name(), run.type(), gaveUp ? "failed" : "retry");
        if (gaveUp) {
            log.error("[outbox] publish gave up. store={}, topic={}, key={}, id={}, attempts={}",
                    store.name(), outbox.message().destination(), outbox.message().partitionKey(),
                    outbox.message().id(), attempts);
        }
    }

    @Override
    public void publishDlq(int batchSize) {
        forEachStore(store -> {
            for (DlqMessage message : store.deadLetters().findReady(batchSize, clock.now())) {
                boolean sent = true;
                try {
                    publisher.publish(message).toCompletableFuture().join();
                } catch (RuntimeException e) {
                    sent = false;
                    log.warn("[dlq] publish failed. store={}, dlqId={}, txId={}",
                            store.name(), message.id(), message.transactionId(), e);
                }
                store.deadLetters().finish(message, sent);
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

    private record Run(OutboxRelayStore store, OutboxDispatchType type, int maxRetryCnt,
                       Duration retryDelay, Scheduler storage) {
    }
}
