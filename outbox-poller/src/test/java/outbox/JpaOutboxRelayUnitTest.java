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
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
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


    private OutboxRelayService relay;

    private List<JpaOutbox> table = List.of();

    @BeforeEach
    void setUp() {
        lenient().when(clock.now()).thenReturn(NOW);
        relay = new OutboxRelayService(
                new OutboxRelayStores(List.of(new OutboxRelayStore("mysql", new JpaOutboxRelayAdapter(jpaOutboxRepository),
                        new JpaDlqRelayAdapter(mock(JpaDlqRepository.class))))),
                outboxPublisher, new SimpleMeterRegistry(), clock);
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

    // 저장 결과가 다음 조회에 보이도록 행 목록을 상태 그대로 돌려주는 가짜 저장소.
    private void givenPending(JpaOutbox... rows) {
        table = List.of(rows);
        lenient().when(jpaOutboxRepository.findByDispatchTypeAndStatusOrderByCreatedAtAscIdAsc(
                any(), eq(OutboxStatus.PENDING), any(Pageable.class)
        )).thenAnswer(invocation -> table.stream()
                .filter(row -> row.getDispatchType() == invocation.getArgument(0))
                .filter(row -> row.getStatus() == OutboxStatus.PENDING)
                .limit(invocation.<Pageable>getArgument(2).getPageSize())
                .toList());
        lenient().when(jpaOutboxRepository.findFirstByDispatchTypeAndStatusAndAggregateTypeAndPartitionKeyOrderByCreatedAtAscIdAsc(
                any(), eq(OutboxStatus.PENDING), any(), any()
        )).thenAnswer(invocation -> table.stream()
                .filter(row -> row.getDispatchType() == invocation.getArgument(0))
                .filter(row -> row.getStatus() == OutboxStatus.PENDING)
                .filter(row -> Objects.equals(row.getDestination(), invocation.getArgument(2)))
                .filter(row -> Objects.equals(row.getPartitionKey(), invocation.getArgument(3)))
                .findFirst());
        lenient().when(jpaOutboxRepository.findById(any())).thenAnswer(invocation -> table.stream()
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
