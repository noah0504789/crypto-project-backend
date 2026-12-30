package outbox;

import org.example.common.outbox.adapter.out.JpaOutboxRelayAdapter;
import org.example.common.outbox.adapter.out.JpaOutboxRepository;
import org.example.common.outbox.adapter.out.JpaOutbox;
import org.example.outboxpoller.outbox.OutboxRelayStore;
import org.example.outboxpoller.outbox.OutboxRelayStores;
import org.example.outboxpoller.outbox.OutboxRelayService;
import org.example.common.dlq.adapter.out.JpaDlqRelayAdapter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.never;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.common.dlq.adapter.out.JpaDlqRepository;

import org.example.common.outbox.application.port.out.EventPublisherPort;
import org.example.common.outbox.application.port.out.OutboxMessage;
import org.example.common.outbox.domain.OutboxDispatchType;
import org.example.common.outbox.domain.OutboxDomainType;
import org.example.common.outbox.domain.OutboxStatus;
import org.example.common.time.Clock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.mockito.Mockito.*;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class JpaOutboxRelayUnitTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    @Mock
    private JpaOutboxRepository jpaOutboxRepository;

    @Mock
    private EventPublisherPort outboxPublisher;

    @Mock
    private Clock clock;

    @Mock
    private ObjectMapper objectMapper;

    private final SimpleMeterRegistry metrics = new SimpleMeterRegistry();

    private OutboxRelayService relay;

    @BeforeEach
    void setUp() {
        lenient().when(clock.now()).thenReturn(NOW);
        relay = relayOf(store("mysql", jpaOutboxRepository));
    }

    @Test
    @DisplayName("dispatchType에 맞는 PENDING outbox를 batchSize만큼 조회한다")
    void publishPending_findsPendingOutboxesByDispatchTypeAndBatchSize() {
        // given
        givenPending();

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);

        // when
        relay.publishPending(OutboxDispatchType.GENERAL, 10, 3, Duration.ZERO);

        // then
        verify(jpaOutboxRepository).findByDispatchTypeAndStatusOrderByCreatedAtAscIdAsc(
                eq(OutboxDispatchType.GENERAL),
                eq(OutboxStatus.PENDING),
                pageableCaptor.capture()
        );

        Pageable pageable = pageableCaptor.getValue();

        assertThat(pageable).isEqualTo(PageRequest.of(0, 10));
    }

    @Test
    @DisplayName("publish에 성공하면 outbox를 PUBLISHED 상태로 변경한다")
    void publishPending_whenPublishSucceeds_marksPublished() {
        // given
        JpaOutbox outbox = createOutbox("outbox-1", OutboxDispatchType.GENERAL);

        givenPending(outbox);

        when(outboxPublisher.publish(outbox.toMessage())).thenReturn(CompletableFuture.completedFuture(null));

        // when
        relay.publishPending(OutboxDispatchType.GENERAL, 10, 3, Duration.ZERO);

        // then
        verify(outboxPublisher).publish(outbox.toMessage());

        assertThat(outbox.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
        assertThat(outbox.getRetryCnt()).isZero();
    }

    @Test
    @DisplayName("publish에 실패하면 retryCnt를 1 증가시킨다")
    void publishPending_whenPublishFails_increasesRetryCount() {
        // given
        JpaOutbox outbox = createOutbox("outbox-1", OutboxDispatchType.GENERAL);

        givenPending(outbox);

        when(outboxPublisher.publish(outbox.toMessage()))
                .thenReturn(CompletableFuture.failedFuture(new RuntimeException("kafka send failed")));

        // when
        relay.publishPending(OutboxDispatchType.GENERAL, 10, 3, Duration.ZERO);

        // then
        assertThat(outbox.getRetryCnt()).isEqualTo(1);
        assertThat(outbox.getStatus()).isEqualTo(OutboxStatus.PENDING);
    }

    @Test
    @DisplayName("publish 실패 후 retryCnt가 maxRetryCnt 이상이면 FAILED 상태로 변경한다")
    void publishPending_whenRetryExhausted_marksFailed() {
        // given
        JpaOutbox outbox = createOutbox("outbox-1", OutboxDispatchType.GENERAL);

        outbox.increaseRetryCnt();
        outbox.increaseRetryCnt();

        givenPending(outbox);

        doThrow(new RuntimeException("kafka send failed"))
                .when(outboxPublisher)
                .publish(outbox.toMessage());

        // when
        relay.publishPending(OutboxDispatchType.GENERAL, 10, 3, Duration.ZERO);

        // then
        assertThat(outbox.getRetryCnt()).isEqualTo(3);
        assertThat(outbox.getStatus()).isEqualTo(OutboxStatus.FAILED);
    }

    @Test
    @DisplayName("ACK를 기다리는 동안 다른 키를 발행하고 실패한 키의 뒤 행은 건너뛴다")
    void publishPending_whenAckFails_skipsSameKeyAndContinuesOtherKey() {
        JpaOutbox first = createOutbox("a", OutboxDispatchType.GENERAL, "room-1");
        JpaOutbox next = createOutbox("b", OutboxDispatchType.GENERAL, "room-1");
        JpaOutbox other = createOutbox("c", OutboxDispatchType.GENERAL, "room-2");
        JpaOutbox otherNext = createOutbox("d", OutboxDispatchType.GENERAL, "room-2");
        CompletableFuture<Void> firstAck = new CompletableFuture<>();
        givenPending(first, next, other, otherNext);
        when(outboxPublisher.publish(first.toMessage())).thenReturn(firstAck);
        when(outboxPublisher.publish(other.toMessage())).thenReturn(CompletableFuture.completedFuture(null));
        when(outboxPublisher.publish(otherNext.toMessage())).thenAnswer(invocation -> {
            assertThat(firstAck.isDone()).isFalse();
            assertThat(first.getStatus()).isEqualTo(OutboxStatus.PENDING);
            assertThat(other.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
            verify(outboxPublisher, never()).publish(next.toMessage());
            firstAck.completeExceptionally(new RuntimeException("broker rejected A"));
            return CompletableFuture.completedFuture(null);
        });

        assertTimeoutPreemptively(Duration.ofSeconds(5),
                () -> relay.publishPending(OutboxDispatchType.GENERAL, 10, 1, Duration.ZERO));

        assertThat(first.getStatus()).isEqualTo(OutboxStatus.FAILED);
        assertThat(next.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(next.getRetryCnt()).isZero();
        assertThat(other.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
        assertThat(otherNext.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
        verify(outboxPublisher, never()).publish(next.toMessage());

        givenPending(next);
        when(outboxPublisher.publish(next.toMessage())).thenReturn(CompletableFuture.completedFuture(null));
        relay.publishPending(OutboxDispatchType.GENERAL, 10, 1, Duration.ZERO);

        assertThat(next.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
    }

    @Test
    @DisplayName("재시도 대기 중인 행과 같은 키의 뒤 행은 대기한다")
    void publishPending_whenRetryIsDeferred_skipsSameKey() {
        JpaOutbox first = createOutbox("a", OutboxDispatchType.GENERAL, "room-1");
        JpaOutbox next = createOutbox("b", OutboxDispatchType.GENERAL, "room-1");
        JpaOutbox other = createOutbox("c", OutboxDispatchType.GENERAL, "room-2");
        first.increaseRetryCnt();
        ReflectionTestUtils.setField(first, "updatedAt", LocalDateTime.ofInstant(NOW, ZoneId.systemDefault()));
        givenPending(first, next, other);
        when(outboxPublisher.publish(other.toMessage())).thenReturn(CompletableFuture.completedFuture(null));

        relay.publishPending(OutboxDispatchType.GENERAL, 10, 21, Duration.ofSeconds(30));

        verify(outboxPublisher, never()).publish(first.toMessage());
        verify(outboxPublisher, never()).publish(next.toMessage());
        assertThat(first.getRetryCnt()).isEqualTo(1);
        assertThat(other.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);

        when(clock.now()).thenReturn(NOW.plusSeconds(30));
        givenPending(first, next);
        when(outboxPublisher.publish(first.toMessage())).thenReturn(CompletableFuture.completedFuture(null));
        when(outboxPublisher.publish(next.toMessage())).thenReturn(CompletableFuture.completedFuture(null));

        relay.publishPending(OutboxDispatchType.GENERAL, 10, 21, Duration.ofSeconds(30));

        assertThat(first.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
        assertThat(next.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
    }

    @Test
    @DisplayName("BROADCAST 타입이면 BROADCAST 조회 조건과 batchSize를 사용한다")
    void publishPending_withBroadcast_usesBroadcastDispatchType() {
        // given
        JpaOutbox outbox = createOutbox("outbox-1", OutboxDispatchType.BROADCAST);

        givenPending(outbox);

        when(outboxPublisher.publish(outbox.toMessage())).thenReturn(CompletableFuture.completedFuture(null));

        // when
        relay.publishPending(OutboxDispatchType.BROADCAST, 20, 5, Duration.ZERO);

        // then
        verify(jpaOutboxRepository).findByDispatchTypeAndStatusOrderByCreatedAtAscIdAsc(
                eq(OutboxDispatchType.BROADCAST),
                eq(OutboxStatus.PENDING),
                eq(PageRequest.of(0, 20))
        );

        verify(outboxPublisher).publish(outbox.toMessage());

        assertThat(outbox.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
    }

    @Test
    @DisplayName("같은 키의 다음 행은 앞 행의 완료 표시 뒤에 보내고 다른 키는 함께 보낸다")
    void publishPending_sendsSameKeyAfterMarkPublishedAndOtherKeysTogether() {
        JpaOutbox first = createOutbox("a", OutboxDispatchType.GENERAL, "room-1");
        JpaOutbox next = createOutbox("b", OutboxDispatchType.GENERAL, "room-1");
        JpaOutbox other = createOutbox("c", OutboxDispatchType.GENERAL, "room-2");
        CompletableFuture<Void> firstAck = new CompletableFuture<>();
        givenPending(first, next, other);
        when(outboxPublisher.publish(first.toMessage())).thenReturn(firstAck);
        when(outboxPublisher.publish(other.toMessage())).thenAnswer(invocation -> {
            assertThat(firstAck.isDone()).isFalse();
            firstAck.complete(null);
            return CompletableFuture.completedFuture(null);
        });
        when(outboxPublisher.publish(next.toMessage())).thenAnswer(invocation -> {
            assertThat(first.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
            return CompletableFuture.completedFuture(null);
        });

        assertTimeoutPreemptively(Duration.ofSeconds(5),
                () -> relay.publishPending(OutboxDispatchType.GENERAL, 10, 3, Duration.ZERO));

        assertThat(List.of(first, next, other)).extracting(JpaOutbox::getStatus).containsOnly(OutboxStatus.PUBLISHED);
    }

    @Test
    @DisplayName("중간 행이 재시도를 기다리면 그 앞까지만 보낸다")
    void publishPending_whenMiddleRowWaitsForRetry_stopsBeforeIt() {
        JpaOutbox first = createOutbox("a", OutboxDispatchType.GENERAL, "room-1");
        JpaOutbox waiting = createOutbox("b", OutboxDispatchType.GENERAL, "room-1");
        JpaOutbox last = createOutbox("c", OutboxDispatchType.GENERAL, "room-1");
        waiting.increaseRetryCnt();
        ReflectionTestUtils.setField(waiting, "updatedAt", LocalDateTime.ofInstant(NOW, ZoneId.systemDefault()));
        givenPending(first, waiting, last);
        when(outboxPublisher.publish(first.toMessage())).thenReturn(CompletableFuture.completedFuture(null));

        relay.publishPending(OutboxDispatchType.GENERAL, 10, 21, Duration.ofSeconds(30));

        assertThat(first.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
        verify(outboxPublisher, never()).publish(waiting.toMessage());
        verify(outboxPublisher, never()).publish(last.toMessage());
    }

    @Test
    @DisplayName("완료 표시 전에 행이 이미 바뀌었으면 그 키만 이번 차례에서 멈춘다")
    void publishPending_whenRowAlreadyChanged_stopsOnlyThatKey() {
        JpaOutbox first = createOutbox("a", OutboxDispatchType.GENERAL, "room-1");
        JpaOutbox next = createOutbox("b", OutboxDispatchType.GENERAL, "room-1");
        JpaOutbox other = createOutbox("c", OutboxDispatchType.GENERAL, "room-2");
        JpaOutbox otherNext = createOutbox("d", OutboxDispatchType.GENERAL, "room-2");
        givenPending(first, next, other, otherNext);
        when(outboxPublisher.publish(first.toMessage())).thenAnswer(invocation -> {
            ReflectionTestUtils.setField(first, "status", OutboxStatus.PUBLISHED);
            return CompletableFuture.completedFuture(null);
        });
        when(outboxPublisher.publish(other.toMessage())).thenReturn(CompletableFuture.completedFuture(null));
        when(outboxPublisher.publish(otherNext.toMessage())).thenReturn(CompletableFuture.completedFuture(null));

        relay.publishPending(OutboxDispatchType.GENERAL, 10, 3, Duration.ZERO);

        verify(outboxPublisher, never()).publish(next.toMessage());
        assertThat(next.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(otherNext.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
    }

    @Test
    @DisplayName("publish가 바로 예외를 던지면 실패로 기록하고 그 키만 멈춘다")
    void publishPending_whenPublishThrows_recordsFailureAndStopsOnlyThatKey() {
        JpaOutbox first = createOutbox("a", OutboxDispatchType.GENERAL, "room-1");
        JpaOutbox next = createOutbox("b", OutboxDispatchType.GENERAL, "room-1");
        JpaOutbox other = createOutbox("c", OutboxDispatchType.GENERAL, "room-2");
        givenPending(first, next, other);
        when(outboxPublisher.publish(first.toMessage())).thenThrow(new IllegalStateException("producer closed"));
        when(outboxPublisher.publish(other.toMessage())).thenReturn(CompletableFuture.completedFuture(null));

        relay.publishPending(OutboxDispatchType.GENERAL, 10, 3, Duration.ZERO);

        assertThat(first.getRetryCnt()).isEqualTo(1);
        assertThat(first.getStatus()).isEqualTo(OutboxStatus.PENDING);
        verify(outboxPublisher, never()).publish(next.toMessage());
        assertThat(other.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
    }

    @Test
    @DisplayName("한 차례에 보내는 전체 건수는 batchSize를 넘지 않는다")
    void publishPending_limitsTotalSendsToBatchSize() {
        JpaOutbox a = createOutbox("a", OutboxDispatchType.GENERAL, "room-1");
        JpaOutbox d = createOutbox("d", OutboxDispatchType.GENERAL, "room-2");
        JpaOutbox b = createOutbox("b", OutboxDispatchType.GENERAL, "room-1");
        JpaOutbox e = createOutbox("e", OutboxDispatchType.GENERAL, "room-2");
        JpaOutbox c = createOutbox("c", OutboxDispatchType.GENERAL, "room-1");
        givenPending(a, d, b, e, c);
        when(outboxPublisher.publish(any(OutboxMessage.class))).thenReturn(CompletableFuture.completedFuture(null));

        relay.publishPending(OutboxDispatchType.GENERAL, 3, 3, Duration.ZERO);

        verify(outboxPublisher, times(3)).publish(any(OutboxMessage.class));
        assertThat(List.of(a, d, b, e, c)).filteredOn(row -> row.getStatus() == OutboxStatus.PUBLISHED).hasSize(3);
    }

    @Test
    @DisplayName("키가 256개를 넘어도 모든 키의 첫 행을 함께 보낸다")
    void publishPending_whenKeysExceedDefaultConcurrency_sendsAllKeysTogether() {
        int keys = 300;
        JpaOutbox[] rows = IntStream.range(0, keys)
                .mapToObj(i -> createOutbox("row-" + i, OutboxDispatchType.GENERAL, "room-" + i))
                .toArray(JpaOutbox[]::new);
        givenPending(rows);
        List<CompletableFuture<Void>> acks = new ArrayList<>();
        when(outboxPublisher.publish(any(OutboxMessage.class))).thenAnswer(invocation -> {
            CompletableFuture<Void> ack = new CompletableFuture<>();
            acks.add(ack);
            if (acks.size() == keys) {
                acks.forEach(pending -> pending.complete(null));
            }
            return ack;
        });

        assertTimeoutPreemptively(Duration.ofSeconds(5),
                () -> relay.publishPending(OutboxDispatchType.GENERAL, keys, 3, Duration.ZERO));

        assertThat(rows).extracting(JpaOutbox::getStatus).containsOnly(OutboxStatus.PUBLISHED);
    }

    @Test
    @DisplayName("DB 오류는 실패로 기록하지 않고 그 저장소만 건너뛴 뒤 다음 저장소를 처리한다")
    void publishPending_whenStorageFails_skipsStoreWithoutRecordingFailure() {
        JpaOutboxRepository secondRepository = mock(JpaOutboxRepository.class);
        relay = relayOf(store("mysql", jpaOutboxRepository), store("chat", secondRepository));
        JpaOutbox broken = createOutbox("a", OutboxDispatchType.GENERAL, "room-1");
        JpaOutbox healthy = createOutbox("b", OutboxDispatchType.GENERAL, "room-2");
        givenPending(jpaOutboxRepository, broken);
        givenPending(secondRepository, healthy);
        when(jpaOutboxRepository.save(any())).thenThrow(new IllegalStateException("db down"));
        when(outboxPublisher.publish(any(OutboxMessage.class))).thenReturn(CompletableFuture.completedFuture(null));

        relay.publishPending(OutboxDispatchType.GENERAL, 10, 3, Duration.ZERO);

        assertThat(broken.getRetryCnt()).isZero();
        assertThat(healthy.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
        assertThat(metrics.counter("outbox.relay.poll.errors", "store", "mysql").count()).isEqualTo(1);
        assertThat(delivery("retry") + delivery("failed")).isZero();
    }

    @Test
    @DisplayName("재시도 중에는 WARN만 남기고 FAILED로 저장할 때만 본문 없이 ERROR를 한 번 남긴다")
    void publishPending_logsErrorOnlyWhenGivingUp(CapturedOutput output) {
        JpaOutbox outbox = createOutbox("a", OutboxDispatchType.GENERAL, "room-1");
        givenPending(outbox);
        when(outboxPublisher.publish(outbox.toMessage())).thenReturn(CompletableFuture.failedFuture(new RuntimeException("nack")));

        relay.publishPending(OutboxDispatchType.GENERAL, 10, 2, Duration.ZERO);
        assertThat(output).contains("[outbox] publish failed.").doesNotContain("[outbox] publish gave up.");

        relay.publishPending(OutboxDispatchType.GENERAL, 10, 2, Duration.ZERO);
        assertThat(outbox.getStatus()).isEqualTo(OutboxStatus.FAILED);
        assertThat(output.getAll().lines().filter(line -> line.contains("[outbox] publish gave up."))).singleElement()
                .asString().contains("ERROR", "store=mysql", "topic=" + outbox.getDestination(), "key=room-1", "id=a", "attempts=2")
                .doesNotContain(outbox.getPayload());
    }

    @Test
    @DisplayName("발행 결과마다 outbox.relay.delivery 지표를 같은 이름과 태그로 센다")
    void publishPending_countsDeliveryResults() {
        JpaOutbox published = createOutbox("a", OutboxDispatchType.GENERAL, "room-1");
        JpaOutbox retry = createOutbox("b", OutboxDispatchType.GENERAL, "room-2");
        JpaOutbox failed = createOutbox("c", OutboxDispatchType.GENERAL, "room-3");
        JpaOutbox lost = createOutbox("d", OutboxDispatchType.GENERAL, "room-4");
        failed.increaseRetryCnt();
        failed.increaseRetryCnt();
        givenPending(published, retry, failed, lost);
        when(outboxPublisher.publish(published.toMessage())).thenReturn(CompletableFuture.completedFuture(null));
        when(outboxPublisher.publish(retry.toMessage())).thenReturn(CompletableFuture.failedFuture(new RuntimeException("nack")));
        when(outboxPublisher.publish(failed.toMessage())).thenReturn(CompletableFuture.failedFuture(new RuntimeException("nack")));
        when(outboxPublisher.publish(lost.toMessage())).thenAnswer(invocation -> {
            ReflectionTestUtils.setField(lost, "status", OutboxStatus.PUBLISHED);
            return CompletableFuture.completedFuture(null);
        });

        relay.publishPending(OutboxDispatchType.GENERAL, 10, 3, Duration.ZERO);

        assertThat(List.of(delivery("published"), delivery("retry"), delivery("failed"), delivery("lost_lease")))
                .containsExactly(1.0, 1.0, 1.0, 1.0);
    }

    @Test
    @DisplayName("ACK가 늦게 와도 모든 ACK를 처리한 뒤에 반환하고 DB는 Kafka 콜백 스레드에서 만지지 않는다")
    void publishPending_waitsForLateAcksAndKeepsStorageOffAckThread() throws InterruptedException {
        JpaOutbox outbox = createOutbox("a", OutboxDispatchType.GENERAL, "room-1");
        givenPending(outbox);
        ScheduledExecutorService kafka = Executors.newSingleThreadScheduledExecutor(task -> new Thread(task, "kafka-ack"));
        List<String> saveThreads = new ArrayList<>();
        when(jpaOutboxRepository.save(any())).thenAnswer(invocation -> {
            saveThreads.add(Thread.currentThread().getName());
            return invocation.getArgument(0);
        });
        when(outboxPublisher.publish(outbox.toMessage())).thenAnswer(invocation -> {
            CompletableFuture<Void> ack = new CompletableFuture<>();
            kafka.schedule(() -> ack.complete(null), 200, TimeUnit.MILLISECONDS);
            return ack;
        });

        try {
            relay.publishPending(OutboxDispatchType.GENERAL, 10, 3, Duration.ZERO);
        } finally {
            kafka.shutdownNow();
            kafka.awaitTermination(1, TimeUnit.SECONDS);
        }

        assertThat(outbox.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
        assertThat(saveThreads).hasSize(1).doesNotContain("kafka-ack");
    }

    @Test
    @DisplayName("종료로 스케줄러를 정리한 뒤 성공 ACK가 오면 실패로 기록하지 않고 행을 PENDING으로 둔다")
    void publishPending_whenAckArrivesAfterClose_doesNotRecordFailure() throws Exception {
        JpaOutbox outbox = createOutbox("a", OutboxDispatchType.GENERAL, "room-1");
        givenPending(outbox);
        CompletableFuture<Void> ack = new CompletableFuture<>();
        CountDownLatch sent = new CountDownLatch(1);
        when(outboxPublisher.publish(outbox.toMessage())).thenAnswer(invocation -> {
            sent.countDown();
            return ack;
        });
        ExecutorService threads = Executors.newFixedThreadPool(2, task -> new Thread(task, "kafka-ack"));

        try {
            Future<?> poll = threads.submit(() -> relay.publishPending(OutboxDispatchType.GENERAL, 10, 1, Duration.ZERO));
            assertThat(sent.await(5, TimeUnit.SECONDS)).isTrue();
            relay.close();
            threads.submit(() -> ack.complete(null)).get(5, TimeUnit.SECONDS);
            poll.get(5, TimeUnit.SECONDS);
        } finally {
            threads.shutdownNow();
        }

        assertThat(outbox.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(outbox.getRetryCnt()).isZero();
        verify(jpaOutboxRepository, never()).save(any());
        assertThat(delivery("retry") + delivery("failed")).isZero();
        assertThat(metrics.counter("outbox.relay.poll.errors", "store", "mysql").count()).isEqualTo(1);
    }

    private OutboxRelayService relayOf(OutboxRelayStore... stores) {
        return new OutboxRelayService(new OutboxRelayStores(List.of(stores)), outboxPublisher, metrics, clock);
    }

    private OutboxRelayStore store(String name, JpaOutboxRepository repository) {
        return new OutboxRelayStore(name, new JpaOutboxRelayAdapter(repository),
                new JpaDlqRelayAdapter(mock(JpaDlqRepository.class)));
    }

    private double delivery(String result) {
        return metrics.counter("outbox.relay.delivery", "store", "mysql", "dispatch", "GENERAL", "result", result).count();
    }

    private void givenPending(JpaOutbox... rows) {
        givenPending(jpaOutboxRepository, rows);
    }

    // 저장 결과가 다음 조회에 보이도록 행 목록을 상태 그대로 돌려주는 가짜 저장소.
    private void givenPending(JpaOutboxRepository repository, JpaOutbox... rows) {
        List<JpaOutbox> table = List.of(rows);
        lenient().when(repository.findByDispatchTypeAndStatusOrderByCreatedAtAscIdAsc(
                any(), eq(OutboxStatus.PENDING), any(Pageable.class)
        )).thenAnswer(invocation -> table.stream()
                .filter(row -> row.getDispatchType() == invocation.getArgument(0))
                .filter(row -> row.getStatus() == OutboxStatus.PENDING)
                .limit(invocation.<Pageable>getArgument(2).getPageSize())
                .toList());
        lenient().when(repository.findById(any())).thenAnswer(invocation -> table.stream()
                .filter(row -> row.getId().equals(invocation.getArgument(0)))
                .findFirst());
    }

    private JpaOutbox createOutbox(String id, OutboxDispatchType dispatchType) {
        return createOutbox(id, dispatchType, "partition-" + id);
    }

    private JpaOutbox createOutbox(String id, OutboxDispatchType dispatchType, String partitionKey) {
        return JpaOutbox.ofPending(
                id,
                "tx-" + id,
                "aggregate-" + id,
                "chat-message-topic",
                partitionKey,
                "{\"message\":\"hello\"}",
                "ChatMessageCreatedEvent",
                OutboxDomainType.CHAT,
                dispatchType
        );
    }
}
