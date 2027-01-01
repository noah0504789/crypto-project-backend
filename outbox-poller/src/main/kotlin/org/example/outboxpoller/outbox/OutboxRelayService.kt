package org.example.outboxpoller.outbox

import io.micrometer.core.instrument.MeterRegistry
import jakarta.annotation.PreDestroy
import org.example.common.outbox.application.port.`in`.OutboxRelayUseCase
import org.example.common.outbox.application.port.out.EventPublisherPort
import org.example.common.outbox.application.port.out.ReadyOutbox
import org.example.common.outbox.domain.OutboxDispatchType
import org.example.common.time.Clock
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import reactor.core.publisher.Mono
import reactor.core.scheduler.Scheduler
import reactor.core.scheduler.Schedulers
import java.time.Duration
import java.util.concurrent.RejectedExecutionException

/** 저장소(MySQL·서비스별 MongoDB)의 미발행 Outbox·DLQ 를 Kafka 로 보낸다. 저장소 접근은 포트로만 한다. */
@Service
class OutboxRelayService(
    stores: OutboxRelayStores,
    private val publisher: EventPublisherPort,
    private val metrics: MeterRegistry,
    private val clock: Clock,
) : OutboxRelayUseCase {

    private val stores: List<OutboxRelayStore> = stores.all

    // 저장소는 타입마다 스레드 하나에서만 만지고, GENERAL 과 BROADCAST 는 서로 기다리지 않는다.
    private val storageSchedulers: Map<OutboxDispatchType, Scheduler> =
        OutboxDispatchType.values().associateWith { Schedulers.newSingle("outbox-relay-${it.name.lowercase()}", true) }

    override fun publishPending(type: OutboxDispatchType, batchSize: Int, maxRetryCnt: Int, retryDelay: Duration) {
        forEachStore { store ->
            val storage = storageSchedulers.getValue(type)
            val run = Run(store, type, maxRetryCnt, retryDelay, storage)
            Mono.fromCallable { store.outbox.findReady(type, batchSize, clock.now(), retryDelay) }
                .flatMapIterable { it }
                .flatMap({ outbox -> publish(run, outbox) }, batchSize)
                .subscribeOn(storage)
                .blockLast()
        }
    }

    @PreDestroy
    fun close() {
        storageSchedulers.values.forEach(Scheduler::dispose)
    }

    // ACK 를 기다리지 않고 조회한 순서대로 보내므로, 전송이 실패하지 않는 한 같은 키는 Kafka 에도 그 순서로 쌓인다.
    private fun publish(run: Run, outbox: ReadyOutbox): Mono<Void> =
        Mono.fromCompletionStage { publisher.publish(outbox.message) }
            .publishOn(run.storage)
            .thenReturn(true)
            .onErrorResume({ error -> !isShutdownRejection(run, error) }) { error ->
                recordFailure(run, outbox, error)
                Mono.empty()
            }
            .doOnNext { markPublished(run, outbox) }
            .then()

    // 종료로 정리된 스케줄러가 ACK를 넘겨받지 못한 경우다. 전송 실패가 아니므로 행을 PENDING 으로 둔다.
    private fun isShutdownRejection(run: Run, error: Throwable): Boolean =
        error is RejectedExecutionException && run.storage.isDisposed

    private fun markPublished(run: Run, outbox: ReadyOutbox) {
        val recorded = run.store.outbox.markPublished(outbox)
        count(run.store.name, run.type, if (recorded) DeliveryResult.PUBLISHED else DeliveryResult.LOST_LEASE)
    }

    private fun recordFailure(run: Run, outbox: ReadyOutbox, error: Throwable) {
        val store = run.store
        val message = outbox.message
        val attempts = outbox.attempts + 1
        log.warn(
            "[outbox] publish failed. store={}, id={}, txId={}, topic={}, attempts={}",
            store.name, message.id, message.transactionId, message.destination, attempts, error,
        )
        val gaveUp = store.outbox.recordFailure(outbox, run.maxRetryCnt, clock.now().plus(run.retryDelay))
        count(store.name, run.type, if (gaveUp) DeliveryResult.FAILED else DeliveryResult.RETRY)
        if (gaveUp) {
            log.error(
                "[outbox] publish gave up. store={}, topic={}, key={}, id={}, attempts={}",
                store.name, message.destination, message.partitionKey, message.id, attempts,
            )
        }
    }

    override fun publishDlq(batchSize: Int) {
        forEachStore { store ->
            for (message in store.deadLetters.findReady(batchSize, clock.now())) {
                val sent = try {
                    publisher.publish(message).toCompletableFuture().join()
                    true
                } catch (e: RuntimeException) {
                    log.warn("[dlq] publish failed. store={}, dlqId={}, txId={}", store.name, message.id, message.transactionId, e)
                    false
                }
                store.deadLetters.finish(message, sent)
            }
        }
    }

    override fun requeueFailed(batchSize: Int): Int {
        var requeued = 0
        forEachStore { store -> requeued += store.outbox.requeueFailed(batchSize) }
        return requeued
    }

    // 저장소마다 오류를 따로 잡아 한 저장소 장애가 다른 저장소 발행을 막지 않게 한다.
    private fun forEachStore(work: (OutboxRelayStore) -> Unit) {
        for (store in stores) {
            try {
                work(store)
            } catch (e: RuntimeException) {
                metrics.counter("outbox.relay.poll.errors", "store", store.name).increment()
                log.error("[outbox] relay poll failed. store={}", store.name, e)
            }
        }
    }

    private fun count(store: String, type: OutboxDispatchType, outcome: DeliveryResult) {
        metrics.counter("outbox.relay.delivery", "store", store, "dispatch", type.name, "result", outcome.tag).increment()
    }

    private enum class DeliveryResult(val tag: String) {
        PUBLISHED("published"),
        LOST_LEASE("lost_lease"),
        FAILED("failed"),
        RETRY("retry"),
    }

    private class Run(
        val store: OutboxRelayStore,
        val type: OutboxDispatchType,
        val maxRetryCnt: Int,
        val retryDelay: Duration,
        val storage: Scheduler,
    )

    private companion object {
        val log = LoggerFactory.getLogger(OutboxRelayService::class.java)
    }
}
