package dlq

import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import java.time.Instant
import java.util.Optional
import java.util.concurrent.CompletableFuture
import org.assertj.core.api.Assertions.assertThat
import org.example.common.dlq.adapter.out.JpaDlq
import org.example.common.dlq.adapter.out.JpaDlqRelayAdapter
import org.example.common.dlq.adapter.out.JpaDlqRepository
import org.example.common.dlq.application.port.out.DlqMessage
import org.example.common.dlq.domain.DlqStatus
import org.example.common.outbox.adapter.out.JpaOutboxRelayAdapter
import org.example.common.outbox.adapter.out.JpaOutboxRepository
import org.example.common.outbox.application.port.out.EventPublisherPort
import org.example.common.outbox.domain.OutboxDomainType
import org.example.common.time.Clock
import org.example.outboxpoller.outbox.OutboxRelayService
import org.example.outboxpoller.outbox.OutboxRelayStore
import org.example.outboxpoller.outbox.OutboxRelayStores
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.ArgumentCaptor
import org.mockito.Mock
import org.mockito.Mockito.`when`
import org.mockito.Mockito.any
import org.mockito.Mockito.doThrow
import org.mockito.Mockito.eq
import org.mockito.Mockito.lenient
import org.mockito.Mockito.mock
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.junit.jupiter.MockitoExtension
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Pageable

@ExtendWith(MockitoExtension::class)
class JpaDlqRelayUnitTest {

    @Mock
    private lateinit var eventPublisher: EventPublisherPort

    @Mock
    private lateinit var jpaDlqRepository: JpaDlqRepository

    @Mock
    private lateinit var clock: Clock

    private lateinit var relay: OutboxRelayService

    private var table = emptyList<JpaDlq>()

    @BeforeEach
    fun setUp() {
        val store = OutboxRelayStore(
            "mysql",
            JpaOutboxRelayAdapter(mock(JpaOutboxRepository::class.java)),
            JpaDlqRelayAdapter(jpaDlqRepository),
        )
        relay = OutboxRelayService(OutboxRelayStores(listOf(store)), eventPublisher, SimpleMeterRegistry(), clock)
        lenient().`when`(clock.now()).thenReturn(Instant.parse("2026-01-01T00:00:00Z"))
        lenient().`when`(eventPublisher.publish(any(DlqMessage::class.java))).thenReturn(CompletableFuture.completedFuture(null))
    }

    @Test
    @DisplayName("PENDING 상태 DLQ 를 batchSize 만큼 한 번에 조회하고, 없으면 발행하지 않는다")
    fun publishPending_findsPendingDlqsByBatchSize() {
        // given
        givenDlqs()

        val pageableCaptor = ArgumentCaptor.forClass(Pageable::class.java)

        // when
        relay.publishDlq(10)

        // then
        verify(jpaDlqRepository).findByStatusOrderByCreatedAtAsc(
                eq(DlqStatus.PENDING),
                pageableCaptor.capture()
        )

        assertThat(pageableCaptor.value)
                .isEqualTo(PageRequest.of(0, 10))

        verifyNoInteractions(eventPublisher)
    }

    @Test
    @DisplayName("DLQ publish에 성공하면 PUBLISHED 상태로 변경한다")
    fun publishPending_whenPublishSucceeds_marksPublished() {
        // given
        val dlq = createDlq("dlq-1")

        givenDlqs(dlq)

        // when
        relay.publishDlq(10)

        // then
        verify(eventPublisher).publish(dlq.toMessage())

        assertThat(dlq.status)
                .isEqualTo(DlqStatus.PUBLISHED)
    }

    @Test
    @DisplayName("DLQ publish에 실패하면 PUBLISH_FAILED 상태로 변경한다")
    fun publishPending_whenPublishFails_marksPublishFailed() {
        // given
        val dlq = createDlq("dlq-1")

        givenDlqs(dlq)

        doThrow(RuntimeException("kafka publish failed"))
                .`when`(eventPublisher)
                .publish(dlq.toMessage())

        // when
        relay.publishDlq(10)

        // then
        verify(eventPublisher).publish(dlq.toMessage())

        assertThat(dlq.status)
                .isEqualTo(DlqStatus.PUBLISH_FAILED)
    }

    @Test
    @DisplayName("한 DLQ publish가 실패해도 다음 DLQ 처리를 계속한다")
    fun publishPending_whenOneFails_continuesNextDlq() {
        // given
        val failedDlq = createDlq("dlq-1")
        val successDlq = createDlq("dlq-2")

        givenDlqs(failedDlq, successDlq)

        doThrow(RuntimeException("first publish failed"))
                .`when`(eventPublisher)
                .publish(failedDlq.toMessage())

        // when
        relay.publishDlq(10)

        // then
        verify(eventPublisher).publish(failedDlq.toMessage())
        verify(eventPublisher).publish(successDlq.toMessage())

        assertThat(failedDlq.status)
                .isEqualTo(DlqStatus.PUBLISH_FAILED)

        assertThat(successDlq.status)
                .isEqualTo(DlqStatus.PUBLISHED)
    }

    @Test
    @DisplayName("한 번 조회한 DLQ를 조회 순서대로 한 건씩 ACK를 받고 보낸다")
    fun publishDlq_readsOnceAndSendsInOrder() {
        val first = createDlq("dlq-1")
        val second = createDlq("dlq-2")
        givenDlqs(first, second)
        `when`(eventPublisher.publish(second.toMessage())).thenAnswer {
            assertThat(first.status).isEqualTo(DlqStatus.PUBLISHED)
            CompletableFuture.completedFuture<Void>(null)
        }

        relay.publishDlq(10)

        assertThat(second.status).isEqualTo(DlqStatus.PUBLISHED)
        verify(jpaDlqRepository, times(1)).findByStatusOrderByCreatedAtAsc(any(), any())
    }

    // 발행 결과가 다음 조회에 보이도록 행 목록을 상태 그대로 돌려주는 가짜 저장소.
    private fun givenDlqs(vararg rows: JpaDlq) {
        table = rows.toList()
        lenient().`when`(jpaDlqRepository.findByStatusOrderByCreatedAtAsc(eq(DlqStatus.PENDING), any(Pageable::class.java)))
            .thenAnswer { invocation ->
                table.filter { it.status == DlqStatus.PENDING }
                    .take(invocation.getArgument<Pageable>(1).pageSize)
            }
        lenient().`when`(jpaDlqRepository.findById(any())).thenAnswer { invocation ->
            Optional.ofNullable(table.firstOrNull { it.id == invocation.getArgument<String>(0) })
        }
    }

    private fun createDlq(id: String): JpaDlq {
        return JpaDlq.ofPending(
                id,
                "outbox-$id",
                "ChatMessageCreatedEvent",
                "aggregate-$id",
                "chat-message-topic",
                "tx-$id",
                OutboxDomainType.CHAT,
                "publish failed",
                "{\"message\":\"hello\"}"
        )
    }
}
