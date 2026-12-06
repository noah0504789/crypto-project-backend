package org.example.common.outbox.adapter.out;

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
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OutboxServiceUnitTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    @Mock
    private JpaOutboxRepository jpaOutboxRepository;

    @Mock
    private ObjectProvider<EventPublisherPort> outboxPublisherProvider;

    @Mock
    private EventPublisherPort outboxPublisher;

    @Mock
    private Clock clock;

    private OutboxService sut;

    @BeforeEach
    void setUp() {
        lenient().when(clock.now()).thenReturn(NOW);
        sut = new OutboxService(jpaOutboxRepository, outboxPublisherProvider, clock);
    }

    @Test
    @DisplayName("outbox 단건을 저장한다")
    void save_delegatesToRepository() {
        // given
        JpaOutbox outbox = createOutbox("outbox-1", OutboxDispatchType.GENERAL);

        // when
        sut.save(outbox);

        // then
        verify(jpaOutboxRepository).save(outbox);
    }

    @Test
    @DisplayName("outbox 목록을 저장한다")
    void saveAll_delegatesToRepository() {
        // given
        List<JpaOutbox> outboxes = List.of(
                createOutbox("outbox-1", OutboxDispatchType.GENERAL),
                createOutbox("outbox-2", OutboxDispatchType.BROADCAST)
        );

        // when
        sut.saveAll(outboxes);

        // then
        verify(jpaOutboxRepository).saveAll(outboxes);
    }

    @Test
    @DisplayName("dispatchType에 맞는 PENDING outbox를 batchSize만큼 조회한다")
    void publishPending_findsPendingOutboxesByDispatchTypeAndBatchSize() {
        // given
        when(outboxPublisherProvider.getObject())
                .thenReturn(outboxPublisher);

        when(jpaOutboxRepository.findByDispatchTypeAndStatusOrderByCreatedAtAscIdAsc(
                eq(OutboxDispatchType.GENERAL),
                eq(OutboxStatus.PENDING),
                any(Pageable.class)
        )).thenReturn(List.of());

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);

        // when
        sut.publishPending(OutboxDispatchType.GENERAL, 10, 3, Duration.ZERO);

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

        when(outboxPublisherProvider.getObject())
                .thenReturn(outboxPublisher);

        when(jpaOutboxRepository.findByDispatchTypeAndStatusOrderByCreatedAtAscIdAsc(
                eq(OutboxDispatchType.GENERAL),
                eq(OutboxStatus.PENDING),
                any(Pageable.class)
        )).thenReturn(List.of(outbox));

        when(outboxPublisher.publish(outbox.toMessage())).thenReturn(CompletableFuture.completedFuture(null));

        // when
        sut.publishPending(OutboxDispatchType.GENERAL, 10, 3, Duration.ZERO);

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

        when(outboxPublisherProvider.getObject())
                .thenReturn(outboxPublisher);

        when(jpaOutboxRepository.findByDispatchTypeAndStatusOrderByCreatedAtAscIdAsc(
                eq(OutboxDispatchType.GENERAL),
                eq(OutboxStatus.PENDING),
                any(Pageable.class)
        )).thenReturn(List.of(outbox));

        when(outboxPublisher.publish(outbox.toMessage()))
                .thenReturn(CompletableFuture.failedFuture(new RuntimeException("kafka send failed")));

        // when
        sut.publishPending(OutboxDispatchType.GENERAL, 10, 3, Duration.ZERO);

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

        when(outboxPublisherProvider.getObject())
                .thenReturn(outboxPublisher);

        when(jpaOutboxRepository.findByDispatchTypeAndStatusOrderByCreatedAtAscIdAsc(
                eq(OutboxDispatchType.GENERAL),
                eq(OutboxStatus.PENDING),
                any(Pageable.class)
        )).thenReturn(List.of(outbox));

        doThrow(new RuntimeException("kafka send failed"))
                .when(outboxPublisher)
                .publish(outbox.toMessage());

        // when
        sut.publishPending(OutboxDispatchType.GENERAL, 10, 3, Duration.ZERO);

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
                () -> sut.publishPending(OutboxDispatchType.GENERAL, 10, 1, Duration.ZERO));

        assertThat(first.getStatus()).isEqualTo(OutboxStatus.FAILED);
        assertThat(next.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(next.getRetryCnt()).isZero();
        assertThat(other.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
        assertThat(otherNext.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
        verify(outboxPublisher, never()).publish(next.toMessage());

        givenPending(next);
        when(outboxPublisher.publish(next.toMessage())).thenReturn(CompletableFuture.completedFuture(null));
        sut.publishPending(OutboxDispatchType.GENERAL, 10, 1, Duration.ZERO);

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

        sut.publishPending(OutboxDispatchType.GENERAL, 10, 21, Duration.ofSeconds(30));

        verify(outboxPublisher, never()).publish(first.toMessage());
        verify(outboxPublisher, never()).publish(next.toMessage());
        assertThat(first.getRetryCnt()).isEqualTo(1);
        assertThat(other.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);

        when(clock.now()).thenReturn(NOW.plusSeconds(30));
        givenPending(first, next);
        when(outboxPublisher.publish(first.toMessage())).thenReturn(CompletableFuture.completedFuture(null));
        when(outboxPublisher.publish(next.toMessage())).thenReturn(CompletableFuture.completedFuture(null));

        sut.publishPending(OutboxDispatchType.GENERAL, 10, 21, Duration.ofSeconds(30));

        assertThat(first.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
        assertThat(next.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
    }

    @Test
    @DisplayName("BROADCAST 타입이면 BROADCAST 조회 조건과 batchSize를 사용한다")
    void publishPending_withBroadcast_usesBroadcastDispatchType() {
        // given
        JpaOutbox outbox = createOutbox("outbox-1", OutboxDispatchType.BROADCAST);

        when(outboxPublisherProvider.getObject())
                .thenReturn(outboxPublisher);

        when(jpaOutboxRepository.findByDispatchTypeAndStatusOrderByCreatedAtAscIdAsc(
                eq(OutboxDispatchType.BROADCAST),
                eq(OutboxStatus.PENDING),
                any(Pageable.class)
        )).thenReturn(List.of(outbox));

        when(outboxPublisher.publish(outbox.toMessage())).thenReturn(CompletableFuture.completedFuture(null));

        // when
        sut.publishPending(OutboxDispatchType.BROADCAST, 20, 5, Duration.ZERO);

        // then
        verify(jpaOutboxRepository).findByDispatchTypeAndStatusOrderByCreatedAtAscIdAsc(
                eq(OutboxDispatchType.BROADCAST),
                eq(OutboxStatus.PENDING),
                eq(PageRequest.of(0, 20))
        );

        verify(outboxPublisher).publish(outbox.toMessage());

        assertThat(outbox.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
    }

    private void givenPending(JpaOutbox... rows) {
        when(outboxPublisherProvider.getObject()).thenReturn(outboxPublisher);
        when(jpaOutboxRepository.findByDispatchTypeAndStatusOrderByCreatedAtAscIdAsc(
                OutboxDispatchType.GENERAL, OutboxStatus.PENDING, PageRequest.of(0, 10)
        )).thenReturn(List.of(rows));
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
