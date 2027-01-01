package outbox

import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Optional
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.assertj.core.api.Assertions.assertThat
import org.example.common.dlq.adapter.out.JpaDlqRelayAdapter
import org.example.common.dlq.adapter.out.JpaDlqRepository
import org.example.common.outbox.adapter.out.JpaOutbox
import org.example.common.outbox.adapter.out.JpaOutboxRelayAdapter
import org.example.common.outbox.adapter.out.JpaOutboxRepository
import org.example.common.outbox.application.port.out.EventPublisherPort
import org.example.common.outbox.application.port.out.OutboxMessage
import org.example.common.outbox.domain.OutboxDispatchType
import org.example.common.outbox.domain.OutboxDomainType
import org.example.common.outbox.domain.OutboxStatus
import org.example.common.time.Clock
import org.example.outboxpoller.outbox.OutboxRelayService
import org.example.outboxpoller.outbox.OutboxRelayStore
import org.example.outboxpoller.outbox.OutboxRelayStores
import org.junit.jupiter.api.Assertions.assertTimeoutPreemptively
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
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.junit.jupiter.MockitoExtension
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Pageable
import org.springframework.test.util.ReflectionTestUtils

@ExtendWith(MockitoExtension::class, OutputCaptureExtension::class)
class JpaOutboxRelayUnitTest {

    private val now = Instant.parse("2026-01-01T00:00:00Z")

    @Mock
    private lateinit var jpaOutboxRepository: JpaOutboxRepository

    @Mock
    private lateinit var outboxPublisher: EventPublisherPort

    @Mock
    private lateinit var clock: Clock

    private val metrics = SimpleMeterRegistry()

    private lateinit var relay: OutboxRelayService

    @BeforeEach
    fun setUp() {
        lenient().`when`(clock.now()).thenReturn(now)
        relay = relayOf(store("mysql", jpaOutboxRepository))
    }

    @Test
    @DisplayName("dispatchType에 맞는 PENDING outbox를 batchSize만큼 조회한다")
    fun publishPending_findsPendingOutboxesByDispatchTypeAndBatchSize() {
        // given
        givenPending()

        val pageableCaptor = ArgumentCaptor.forClass(Pageable::class.java)

        // when
        relay.publishPending(OutboxDispatchType.GENERAL, 10, 3, Duration.ofSeconds(30))

        // then
        verify(jpaOutboxRepository).findReady(
                eq(OutboxDispatchType.GENERAL),
                eq(OutboxStatus.PENDING),
                eq(LocalDateTime.ofInstant(now, ZoneId.systemDefault()).minusSeconds(30)),
                pageableCaptor.capture()
        )

        val pageable = pageableCaptor.value

        assertThat(pageable).isEqualTo(PageRequest.of(0, 10))
    }

    @Test
    @DisplayName("publish에 성공하면 outbox를 PUBLISHED 상태로 변경한다")
    fun publishPending_whenPublishSucceeds_marksPublished() {
        // given
        val outbox = createOutbox("outbox-1", OutboxDispatchType.GENERAL)

        givenPending(outbox)

        `when`(outboxPublisher.publish(outbox.toMessage())).thenReturn(CompletableFuture.completedFuture(null))

        // when
        relay.publishPending(OutboxDispatchType.GENERAL, 10, 3, Duration.ZERO)

        // then
        verify(outboxPublisher).publish(outbox.toMessage())

        assertThat(outbox.status).isEqualTo(OutboxStatus.PUBLISHED)
        assertThat(outbox.retryCnt).isZero()
    }

    @Test
    @DisplayName("publish에 실패하면 retryCnt를 1 증가시킨다")
    fun publishPending_whenPublishFails_increasesRetryCount() {
        // given
        val outbox = createOutbox("outbox-1", OutboxDispatchType.GENERAL)

        givenPending(outbox)

        `when`(outboxPublisher.publish(outbox.toMessage()))
                .thenReturn(CompletableFuture.failedFuture(RuntimeException("kafka send failed")))

        // when
        relay.publishPending(OutboxDispatchType.GENERAL, 10, 3, Duration.ZERO)

        // then
        assertThat(outbox.retryCnt).isEqualTo(1)
        assertThat(outbox.status).isEqualTo(OutboxStatus.PENDING)
    }

    @Test
    @DisplayName("publish 실패 후 retryCnt가 maxRetryCnt 이상이면 FAILED 상태로 변경한다")
    fun publishPending_whenRetryExhausted_marksFailed() {
        // given
        val outbox = createOutbox("outbox-1", OutboxDispatchType.GENERAL)

        outbox.increaseRetryCnt()
        outbox.increaseRetryCnt()

        givenPending(outbox)

        doThrow(RuntimeException("kafka send failed"))
                .`when`(outboxPublisher)
                .publish(outbox.toMessage())

        // when
        relay.publishPending(OutboxDispatchType.GENERAL, 10, 3, Duration.ZERO)

        // then
        assertThat(outbox.retryCnt).isEqualTo(3)
        assertThat(outbox.status).isEqualTo(OutboxStatus.FAILED)
    }

    @Test
    @DisplayName("한 건이 실패해도 같은 키의 뒤 건을 보낸다")
    fun publishPending_whenOneFails_stillSendsSameKey() {
        val first = createOutbox("a", OutboxDispatchType.GENERAL, "room-1")
        val next = createOutbox("b", OutboxDispatchType.GENERAL, "room-1")
        givenPending(first, next)
        `when`(outboxPublisher.publish(first.toMessage())).thenReturn(CompletableFuture.failedFuture(RuntimeException("nack")))
        `when`(outboxPublisher.publish(next.toMessage())).thenReturn(CompletableFuture.completedFuture(null))

        relay.publishPending(OutboxDispatchType.GENERAL, 10, 3, Duration.ZERO)

        assertThat(first.status).isEqualTo(OutboxStatus.PENDING)
        assertThat(first.retryCnt).isEqualTo(1)
        assertThat(next.status).isEqualTo(OutboxStatus.PUBLISHED)
    }

    @Test
    @DisplayName("BROADCAST 타입이면 BROADCAST 조회 조건과 batchSize를 사용한다")
    fun publishPending_withBroadcast_usesBroadcastDispatchType() {
        // given
        val outbox = createOutbox("outbox-1", OutboxDispatchType.BROADCAST)

        givenPending(outbox)

        `when`(outboxPublisher.publish(outbox.toMessage())).thenReturn(CompletableFuture.completedFuture(null))

        // when
        relay.publishPending(OutboxDispatchType.BROADCAST, 20, 5, Duration.ZERO)

        // then
        verify(jpaOutboxRepository).findReady(
                eq(OutboxDispatchType.BROADCAST),
                eq(OutboxStatus.PENDING),
                any(),
                eq(PageRequest.of(0, 20))
        )

        verify(outboxPublisher).publish(outbox.toMessage())

        assertThat(outbox.status).isEqualTo(OutboxStatus.PUBLISHED)
    }

    @Test
    @DisplayName("같은 키도 ACK를 기다리지 않고 조회한 순서대로 보낸다")
    fun publishPending_sendsInQueryOrderWithoutWaitingForAck() {
        val first = createOutbox("a", OutboxDispatchType.GENERAL, "room-1")
        val next = createOutbox("b", OutboxDispatchType.GENERAL, "room-1")
        val other = createOutbox("c", OutboxDispatchType.GENERAL, "room-2")
        givenPending(first, next, other)
        val sent = mutableListOf<String>()
        val acks = mutableListOf<CompletableFuture<Void>>()
        `when`(outboxPublisher.publish(any(OutboxMessage::class.java))).thenAnswer { invocation ->
            sent.add(invocation.getArgument<OutboxMessage>(0).id())
            val ack = CompletableFuture<Void>()
            acks.add(ack)
            if (acks.size == 3) {
                acks.forEach { it.complete(null) }
            }
            ack
        }

        assertTimeoutPreemptively(Duration.ofSeconds(5)) { relay.publishPending(OutboxDispatchType.GENERAL, 10, 3, Duration.ZERO) }

        assertThat(sent).containsExactly("a", "b", "c")
        assertThat(listOf(first, next, other).map { it.status }).containsOnly(OutboxStatus.PUBLISHED)
    }

    @Test
    @DisplayName("publish가 바로 예외를 던져도 실패로 기록하고 나머지를 보낸다")
    fun publishPending_whenPublishThrows_recordsFailureAndContinues() {
        val first = createOutbox("a", OutboxDispatchType.GENERAL, "room-1")
        val next = createOutbox("b", OutboxDispatchType.GENERAL, "room-1")
        givenPending(first, next)
        `when`(outboxPublisher.publish(first.toMessage())).thenThrow(IllegalStateException("producer closed"))
        `when`(outboxPublisher.publish(next.toMessage())).thenReturn(CompletableFuture.completedFuture(null))

        relay.publishPending(OutboxDispatchType.GENERAL, 10, 3, Duration.ZERO)

        assertThat(first.retryCnt).isEqualTo(1)
        assertThat(first.status).isEqualTo(OutboxStatus.PENDING)
        assertThat(next.status).isEqualTo(OutboxStatus.PUBLISHED)
    }

    @Test
    @DisplayName("한 차례에 보내는 전체 건수는 batchSize를 넘지 않는다")
    fun publishPending_limitsTotalSendsToBatchSize() {
        val a = createOutbox("a", OutboxDispatchType.GENERAL, "room-1")
        val d = createOutbox("d", OutboxDispatchType.GENERAL, "room-2")
        val b = createOutbox("b", OutboxDispatchType.GENERAL, "room-1")
        val e = createOutbox("e", OutboxDispatchType.GENERAL, "room-2")
        val c = createOutbox("c", OutboxDispatchType.GENERAL, "room-1")
        givenPending(a, d, b, e, c)
        `when`(outboxPublisher.publish(any(OutboxMessage::class.java))).thenReturn(CompletableFuture.completedFuture(null))

        relay.publishPending(OutboxDispatchType.GENERAL, 3, 3, Duration.ZERO)

        verify(outboxPublisher, times(3)).publish(any(OutboxMessage::class.java))
        assertThat(listOf(a, d, b, e, c).filter { it.status == OutboxStatus.PUBLISHED }).hasSize(3)
    }

    @Test
    @DisplayName("256건을 넘어도 배치 전체를 함께 보낸다")
    fun publishPending_whenRowsExceedDefaultConcurrency_sendsAllTogether() {
        val keys = 300
        val rows = Array(keys) { i -> createOutbox("row-$i", OutboxDispatchType.GENERAL, "room-$i") }
        givenPending(*rows)
        val acks = mutableListOf<CompletableFuture<Void>>()
        `when`(outboxPublisher.publish(any(OutboxMessage::class.java))).thenAnswer {
            val ack = CompletableFuture<Void>()
            acks.add(ack)
            if (acks.size == keys) {
                acks.forEach { it.complete(null) }
            }
            ack
        }

        assertTimeoutPreemptively(Duration.ofSeconds(5)) { relay.publishPending(OutboxDispatchType.GENERAL, keys, 3, Duration.ZERO) }

        assertThat(rows.map { it.status }).containsOnly(OutboxStatus.PUBLISHED)
    }

    @Test
    @DisplayName("DB 오류는 실패로 기록하지 않고 그 저장소만 건너뛴 뒤 다음 저장소를 처리한다")
    fun publishPending_whenStorageFails_skipsStoreWithoutRecordingFailure() {
        val secondRepository = mock(JpaOutboxRepository::class.java)
        relay = relayOf(store("mysql", jpaOutboxRepository), store("chat", secondRepository))
        val broken = createOutbox("a", OutboxDispatchType.GENERAL, "room-1")
        val healthy = createOutbox("b", OutboxDispatchType.GENERAL, "room-2")
        givenPending(jpaOutboxRepository, broken)
        givenPending(secondRepository, healthy)
        `when`(jpaOutboxRepository.save(any<JpaOutbox>())).thenThrow(IllegalStateException("db down"))
        `when`(outboxPublisher.publish(any(OutboxMessage::class.java))).thenReturn(CompletableFuture.completedFuture(null))

        relay.publishPending(OutboxDispatchType.GENERAL, 10, 3, Duration.ZERO)

        assertThat(broken.retryCnt).isZero()
        assertThat(healthy.status).isEqualTo(OutboxStatus.PUBLISHED)
        assertThat(metrics.counter("outbox.relay.poll.errors", "store", "mysql").count()).isEqualTo(1.0)
        assertThat(delivery("retry") + delivery("failed")).isZero()
    }

    @Test
    @DisplayName("재시도 중에는 WARN만 남기고 FAILED로 저장할 때만 본문 없이 ERROR를 한 번 남긴다")
    fun publishPending_logsErrorOnlyWhenGivingUp(output: CapturedOutput) {
        val outbox = createOutbox("a", OutboxDispatchType.GENERAL, "room-1")
        givenPending(outbox)
        `when`(outboxPublisher.publish(outbox.toMessage())).thenReturn(CompletableFuture.failedFuture(RuntimeException("nack")))

        relay.publishPending(OutboxDispatchType.GENERAL, 10, 2, Duration.ZERO)
        assertThat(output).contains("[outbox] publish failed.").doesNotContain("[outbox] publish gave up.")

        relay.publishPending(OutboxDispatchType.GENERAL, 10, 2, Duration.ZERO)
        assertThat(outbox.status).isEqualTo(OutboxStatus.FAILED)
        assertThat(output.all.lines().filter { line -> line.contains("[outbox] publish gave up.") }).singleElement()
                .asString().contains("ERROR", "store=mysql", "topic=${outbox.destination}", "key=room-1", "id=a", "attempts=2")
                .doesNotContain(outbox.payload)
    }

    @Test
    @DisplayName("발행 결과마다 outbox.relay.delivery 지표를 같은 이름과 태그로 센다")
    fun publishPending_countsDeliveryResults() {
        val published = createOutbox("a", OutboxDispatchType.GENERAL, "room-1")
        val retry = createOutbox("b", OutboxDispatchType.GENERAL, "room-2")
        val failed = createOutbox("c", OutboxDispatchType.GENERAL, "room-3")
        val lost = createOutbox("d", OutboxDispatchType.GENERAL, "room-4")
        failed.increaseRetryCnt()
        failed.increaseRetryCnt()
        givenPending(published, retry, failed, lost)
        `when`(outboxPublisher.publish(published.toMessage())).thenReturn(CompletableFuture.completedFuture(null))
        `when`(outboxPublisher.publish(retry.toMessage())).thenReturn(CompletableFuture.failedFuture(RuntimeException("nack")))
        `when`(outboxPublisher.publish(failed.toMessage())).thenReturn(CompletableFuture.failedFuture(RuntimeException("nack")))
        `when`(outboxPublisher.publish(lost.toMessage())).thenAnswer {
            ReflectionTestUtils.setField(lost, "status", OutboxStatus.PUBLISHED)
            CompletableFuture.completedFuture<Void>(null)
        }

        relay.publishPending(OutboxDispatchType.GENERAL, 10, 3, Duration.ZERO)

        assertThat(listOf(delivery("published"), delivery("retry"), delivery("failed"), delivery("lost_lease")))
                .containsExactly(1.0, 1.0, 1.0, 1.0)
    }

    @Test
    @DisplayName("ACK가 늦게 와도 모든 ACK를 처리한 뒤에 반환하고 DB는 Kafka 콜백 스레드에서 만지지 않는다")
    fun publishPending_waitsForLateAcksAndKeepsStorageOffAckThread() {
        val outbox = createOutbox("a", OutboxDispatchType.GENERAL, "room-1")
        givenPending(outbox)
        val kafka = Executors.newSingleThreadScheduledExecutor { task -> Thread(task, "kafka-ack") }
        val saveThreads = mutableListOf<String>()
        `when`(jpaOutboxRepository.save(any<JpaOutbox>())).thenAnswer { invocation ->
            saveThreads.add(Thread.currentThread().name)
            invocation.getArgument<JpaOutbox>(0)
        }
        `when`(outboxPublisher.publish(outbox.toMessage())).thenAnswer {
            val ack = CompletableFuture<Void>()
            kafka.schedule({ ack.complete(null) }, 200, TimeUnit.MILLISECONDS)
            ack
        }

        try {
            relay.publishPending(OutboxDispatchType.GENERAL, 10, 3, Duration.ZERO)
        } finally {
            kafka.shutdownNow()
            kafka.awaitTermination(1, TimeUnit.SECONDS)
        }

        assertThat(outbox.status).isEqualTo(OutboxStatus.PUBLISHED)
        assertThat(saveThreads).hasSize(1).doesNotContain("kafka-ack")
    }

    @Test
    @DisplayName("종료로 스케줄러를 정리한 뒤 성공 ACK가 오면 실패로 기록하지 않고 행을 PENDING으로 둔다")
    fun publishPending_whenAckArrivesAfterClose_doesNotRecordFailure() {
        val outbox = createOutbox("a", OutboxDispatchType.GENERAL, "room-1")
        givenPending(outbox)
        val ack = CompletableFuture<Void>()
        val sent = CountDownLatch(1)
        `when`(outboxPublisher.publish(outbox.toMessage())).thenAnswer {
            sent.countDown()
            ack
        }
        val threads = Executors.newFixedThreadPool(2) { task -> Thread(task, "kafka-ack") }

        try {
            val poll = threads.submit { relay.publishPending(OutboxDispatchType.GENERAL, 10, 1, Duration.ZERO) }
            assertThat(sent.await(5, TimeUnit.SECONDS)).isTrue()
            relay.close()
            threads.submit { ack.complete(null) }.get(5, TimeUnit.SECONDS)
            poll.get(5, TimeUnit.SECONDS)
        } finally {
            threads.shutdownNow()
        }

        assertThat(outbox.status).isEqualTo(OutboxStatus.PENDING)
        assertThat(outbox.retryCnt).isZero()
        verify(jpaOutboxRepository, never()).save(any<JpaOutbox>())
        assertThat(delivery("retry") + delivery("failed")).isZero()
        assertThat(metrics.counter("outbox.relay.poll.errors", "store", "mysql").count()).isEqualTo(1.0)
    }

    private fun relayOf(vararg stores: OutboxRelayStore): OutboxRelayService {
        return OutboxRelayService(OutboxRelayStores(stores.toList()), outboxPublisher, metrics, clock)
    }

    private fun store(name: String, repository: JpaOutboxRepository): OutboxRelayStore {
        return OutboxRelayStore(name, JpaOutboxRelayAdapter(repository),
                JpaDlqRelayAdapter(mock(JpaDlqRepository::class.java)))
    }

    private fun delivery(result: String): Double {
        return metrics.counter("outbox.relay.delivery", "store", "mysql", "dispatch", "GENERAL", "result", result).count()
    }

    private fun givenPending(vararg rows: JpaOutbox) {
        givenPending(jpaOutboxRepository, *rows)
    }

    // 저장 결과가 다음 조회에 보이도록 행 목록을 상태 그대로 돌려주는 가짜 저장소.
    private fun givenPending(repository: JpaOutboxRepository, vararg rows: JpaOutbox) {
        val table = rows.toList()
        lenient().`when`(repository.findReady(
                any(), eq(OutboxStatus.PENDING), any(), any(Pageable::class.java)
        )).thenAnswer { invocation ->
            table
                .filter { it.dispatchType == invocation.getArgument<OutboxDispatchType>(0) }
                .filter { it.status == OutboxStatus.PENDING }
                .take(invocation.getArgument<Pageable>(3).pageSize)
        }
        lenient().`when`(repository.findById(any())).thenAnswer { invocation ->
            Optional.ofNullable(table.firstOrNull { it.id == invocation.getArgument<String>(0) })
        }
    }

    private fun createOutbox(id: String, dispatchType: OutboxDispatchType): JpaOutbox {
        return createOutbox(id, dispatchType, "partition-$id")
    }

    private fun createOutbox(id: String, dispatchType: OutboxDispatchType, partitionKey: String): JpaOutbox {
        return JpaOutbox.ofPending(
                id,
                "tx-$id",
                "aggregate-$id",
                "chat-message-topic",
                partitionKey,
                "{\"message\":\"hello\"}",
                "ChatMessageCreatedEvent",
                OutboxDomainType.CHAT,
                dispatchType
        )
    }
}
