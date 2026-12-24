package dlq;

import org.example.common.dlq.adapter.out.JpaDlqRelayAdapter;
import org.example.common.dlq.adapter.out.JpaDlqRepository;
import org.example.common.dlq.adapter.out.JpaDlq;
import org.example.common.outbox.adapter.out.JpaOutboxRepository;
import org.example.common.outbox.adapter.out.JpaOutboxRelayAdapter;
import org.example.outboxpoller.outbox.OutboxRelayStore;
import org.example.outboxpoller.outbox.OutboxRelayStores;
import org.example.outboxpoller.outbox.OutboxRelayService;
import org.example.common.outbox.adapter.out.JpaOutboxRelayAdapter;
import org.example.common.dlq.application.port.out.DlqMessage;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.common.time.Clock;

import org.example.common.outbox.adapter.out.JpaOutboxRepository;


import org.example.common.outbox.application.port.out.EventPublisherPort;
import org.example.common.dlq.domain.DlqStatus;
import org.example.common.outbox.domain.OutboxDomainType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class JpaDlqRelayUnitTest {

    @Mock
    private EventPublisherPort eventPublisher;

    @Mock
    private JpaDlqRepository jpaDlqRepository;

    @Mock
    private Clock clock;

    @Mock
    private ObjectMapper objectMapper;


    private OutboxRelayService relay;

    private List<JpaDlq> table = List.of();

    @BeforeEach
    void setUp() {
        relay = new OutboxRelayService(
                new OutboxRelayStores(List.of(new OutboxRelayStore("mysql", new JpaOutboxRelayAdapter(mock(JpaOutboxRepository.class)),
                        new JpaDlqRelayAdapter(jpaDlqRepository)))),
                eventPublisher, new SimpleMeterRegistry(), clock);
        lenient().when(clock.now()).thenReturn(Instant.parse("2026-01-01T00:00:00Z"));
        lenient().when(eventPublisher.publish(any(DlqMessage.class))).thenReturn(CompletableFuture.completedFuture(null));
    }

    @Test
    @DisplayName("PENDING 상태 DLQ 를 batchSize 만큼 한 번에 조회하고, 없으면 발행하지 않는다")
    void publishPending_findsPendingDlqsByBatchSize() {
        // given
        givenDlqs();

        ArgumentCaptor<Pageable> pageableCaptor =
                ArgumentCaptor.forClass(Pageable.class);

        // when
        relay.publishDlq(10);

        // then
        verify(jpaDlqRepository).findByStatusOrderByCreatedAtAsc(
                eq(DlqStatus.PENDING),
                pageableCaptor.capture()
        );

        assertThat(pageableCaptor.getValue())
                .isEqualTo(PageRequest.of(0, 10));

        verifyNoInteractions(eventPublisher);
    }

    @Test
    @DisplayName("DLQ publish에 성공하면 PUBLISHED 상태로 변경한다")
    void publishPending_whenPublishSucceeds_marksPublished() {
        // given
        JpaDlq dlq = createDlq("dlq-1");

        givenDlqs(dlq);

        // when
        relay.publishDlq(10);

        // then
        verify(eventPublisher).publish(dlq.toMessage());

        assertThat(dlq.getStatus())
                .isEqualTo(DlqStatus.PUBLISHED);
    }

    @Test
    @DisplayName("DLQ publish에 실패하면 PUBLISH_FAILED 상태로 변경한다")
    void publishPending_whenPublishFails_marksPublishFailed() {
        // given
        JpaDlq dlq = createDlq("dlq-1");

        givenDlqs(dlq);

        doThrow(new RuntimeException("kafka publish failed"))
                .when(eventPublisher)
                .publish(dlq.toMessage());

        // when
        relay.publishDlq(10);

        // then
        verify(eventPublisher).publish(dlq.toMessage());

        assertThat(dlq.getStatus())
                .isEqualTo(DlqStatus.PUBLISH_FAILED);
    }

    @Test
    @DisplayName("한 DLQ publish가 실패해도 다음 DLQ 처리를 계속한다")
    void publishPending_whenOneFails_continuesNextDlq() {
        // given
        JpaDlq failedDlq = createDlq("dlq-1");
        JpaDlq successDlq = createDlq("dlq-2");

        givenDlqs(failedDlq, successDlq);

        doThrow(new RuntimeException("first publish failed"))
                .when(eventPublisher)
                .publish(failedDlq.toMessage());

        // when
        relay.publishDlq(10);

        // then
        verify(eventPublisher).publish(failedDlq.toMessage());
        verify(eventPublisher).publish(successDlq.toMessage());

        assertThat(failedDlq.getStatus())
                .isEqualTo(DlqStatus.PUBLISH_FAILED);

        assertThat(successDlq.getStatus())
                .isEqualTo(DlqStatus.PUBLISHED);
    }

    @Test
    @DisplayName("한 번 조회한 DLQ를 조회 순서대로 한 건씩 ACK를 받고 보낸다")
    void publishDlq_readsOnceAndSendsInOrder() {
        JpaDlq first = createDlq("dlq-1");
        JpaDlq second = createDlq("dlq-2");
        givenDlqs(first, second);
        when(eventPublisher.publish(second.toMessage())).thenAnswer(invocation -> {
            assertThat(first.getStatus()).isEqualTo(DlqStatus.PUBLISHED);
            return CompletableFuture.completedFuture(null);
        });

        relay.publishDlq(10);

        assertThat(second.getStatus()).isEqualTo(DlqStatus.PUBLISHED);
        verify(jpaDlqRepository, times(1)).findByStatusOrderByCreatedAtAsc(any(), any());
    }

    // 발행 결과가 다음 조회에 보이도록 행 목록을 상태 그대로 돌려주는 가짜 저장소.
    private void givenDlqs(JpaDlq... rows) {
        table = List.of(rows);
        lenient().when(jpaDlqRepository.findByStatusOrderByCreatedAtAsc(eq(DlqStatus.PENDING), any(Pageable.class)))
                .thenAnswer(invocation -> table.stream()
                        .filter(row -> row.getStatus() == DlqStatus.PENDING)
                        .limit(invocation.<Pageable>getArgument(1).getPageSize())
                        .toList());
        lenient().when(jpaDlqRepository.findById(any())).thenAnswer(invocation -> table.stream()
                .filter(row -> row.getId().equals(invocation.getArgument(0)))
                .findFirst());
    }

    private JpaDlq createDlq(String id) {
        return JpaDlq.ofPending(
                id,
                "outbox-" + id,
                "ChatMessageCreatedEvent",
                "aggregate-" + id,
                "chat-message-topic",
                "tx-" + id,
                OutboxDomainType.CHAT,
                "publish failed",
                "{\"message\":\"hello\"}"
        );
    }
}
