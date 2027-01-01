package org.example.outboxpoller

import com.mongodb.client.MongoClients
import com.mongodb.client.model.Filters.eq
import java.nio.charset.StandardCharsets
import java.time.Duration
import java.time.Instant
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.apache.kafka.clients.consumer.KafkaConsumer
import org.apache.kafka.common.TopicPartition
import org.apache.kafka.common.serialization.StringDeserializer
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.example.common.dlq.adapter.out.mongo.MongoDlq
import org.example.common.dlq.domain.DlqStatus
import org.example.common.outbox.adapter.out.JpaOutbox
import org.example.common.outbox.adapter.out.JpaOutboxRelayAdapter
import org.example.common.outbox.adapter.out.JpaOutboxRepository
import org.example.common.outbox.adapter.out.mongo.MongoOutbox
import org.example.common.outbox.application.port.`in`.OutboxRelayUseCase
import org.example.common.outbox.domain.OutboxDispatchType
import org.example.common.outbox.domain.OutboxDomainType
import org.example.common.outbox.domain.OutboxStatus
import org.example.common.test.testcontainer.KafkaTestContainer
import org.example.common.test.testcontainer.MongoDBTestContainer
import org.example.common.test.testcontainer.ReadWriteMysqlTestContainerInitializer
import org.example.outboxpoller.outbox.OutboxEventScheduler
import org.example.outboxpoller.outbox.OutboxPollerProperties
import org.example.outboxpoller.outbox.failed.FailedOutboxPollerState
import org.junit.jupiter.api.Disabled
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.mock
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.http.HttpEntity
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.scheduling.TaskScheduler
import org.springframework.test.annotation.DirtiesContext
import org.springframework.test.context.ContextConfiguration
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers

@Testcontainers
@DirtiesContext
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = [
        "spring.sql.init.mode=never",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "poller.outbox.general.enabled=false",
        "poller.outbox.broadcast.enabled=true",
        "poller.dlq.enabled=true",
        "poller.dlq.fixed-delay-ms=300",
        "poller.outbox-failed.fixed-delay-ms=100",
        "spring.cloud.stream.kafka.binder.producer-properties[request.timeout.ms]=1500",
        "spring.cloud.stream.kafka.binder.producer-properties[delivery.timeout.ms]=6000"
])
@ContextConfiguration(initializers = [ReadWriteMysqlTestContainerInitializer::class])
class BootSmokeTest {

    @Autowired
    private lateinit var restTemplate: TestRestTemplate

    @Autowired
    private lateinit var outboxService: OutboxRelayUseCase

    @Autowired
    private lateinit var repository: JpaOutboxRepository

    @Autowired
    private lateinit var relayStore: JpaOutboxRelayAdapter

    @Autowired
    private lateinit var taskScheduler: TaskScheduler

    @Autowired
    private lateinit var failedOutboxPollerState: FailedOutboxPollerState

    companion object {
        private const val TOPIC = "outbox-broker-test"

        @Container
        private val KAFKA = KafkaTestContainer()

        @Container
        private val MONGO = MongoDBTestContainer()

        @JvmStatic
        @DynamicPropertySource
        fun kafkaProperties(registry: DynamicPropertyRegistry) {
            registry.add("spring.cloud.stream.kafka.binder.brokers", KAFKA::getBootstrapServers)
            registry.add("spring.data.mongodb.uri") { MONGO.getReplicaSetUrl("admin") }
            registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers)
        }
    }

    @Test
    @DisplayName("MongoDB 방송과 DLQ가 실제 Kafka에 전달된 뒤 발행 완료된다")
    fun relaysMongoEventsAndDeadLetters() {
        val topic = "outbox-mongo-test"
        MongoClients.create(MONGO.getReplicaSetUrl("chat")).use { client ->
            consumer().use { consumer ->
                val rows = client.getDatabase("chat").getCollection("outbox")
                rows.withDocumentClass(MongoOutbox::class.java).insertOne(MongoOutbox("broadcast", "tx", "broadcast.v1",
                        "id", MongoOutbox.Stream(topic, "room"), OutboxDispatchType.BROADCAST,
                        "{}", Instant.now(), Instant.EPOCH, 0, true, OutboxStatus.PENDING, null))
                rows.withDocumentClass(MongoDlq::class.java).insertOne(MongoDlq("retry", "tx", "retry.v1", "room",
                        topic, OutboxDomainType.CHAT, "id", "error", "{}", Instant.now(), Instant.EPOCH,
                        "DLQ", DlqStatus.PENDING))
                await().atMost(Duration.ofSeconds(30)).untilAsserted { assertThat(rows.countDocuments(eq("status", "PUBLISHED"))).isEqualTo(2L) }
                val partitions = consumer.partitionsFor(topic).map { partition -> TopicPartition(topic, partition.partition()) }
                consumer.assign(partitions)
                consumer.seekToBeginning(partitions)
                val types = mutableListOf<String>()
                await().atMost(Duration.ofSeconds(10)).untilAsserted {
                    consumer.poll(Duration.ofMillis(250)).forEach { record ->
                        types.add(String(record.headers().lastHeader("__TypeId__").value(), StandardCharsets.UTF_8))
                    }
                    assertThat(types).contains("broadcast.v1", "retry.v1")
                }
            }
        }
    }

    @Test
    @DisplayName("ApplicationContext가 정상 부팅된다")
    fun contextLoads() {
        val response = restTemplate.getForEntity("/actuator/health/liveness", Map::class.java)

        assertThat(response.statusCode).isEqualTo(HttpStatus.OK)
        assertThat(response.body?.get("status")).isEqualTo("UP")
    }

    @Test
    @DisplayName("FAILED 복구 API로 비활성 상태의 폴러를 켜고 끈다")
    fun failedOutboxPoller_canBeStartedAndStoppedOverHttp() {
        assertThat(failedOutboxPollerState.isEnabled).isFalse()
        val failed = pending("failed-test", "failed-control")
        failed.increaseRetryCnt()
        failed.markFailed()
        repository.saveAndFlush(failed)

        try {
            val start = restTemplate.exchange(
                    "/failed-outbox-poller/start", HttpMethod.PUT, HttpEntity.EMPTY, String::class.java
            )
            assertThat(start.statusCode).isEqualTo(HttpStatus.OK)
            assertThat(start.body).isEqualTo("failed outbox poller start")
            assertThat(failedOutboxPollerState.isEnabled).isTrue()
            await().atMost(Duration.ofSeconds(10)).untilAsserted {
                val requeued = repository.findById(failed.id).orElseThrow()
                assertThat(requeued.status).isEqualTo(OutboxStatus.PENDING)
                assertThat(requeued.retryCnt).isZero()
            }
        } finally {
            val stop = restTemplate.exchange(
                    "/failed-outbox-poller/stop", HttpMethod.PUT, HttpEntity.EMPTY, String::class.java
            )
            repository.deleteById(failed.id)
            assertThat(stop.statusCode).isEqualTo(HttpStatus.OK)
            assertThat(stop.body).isEqualTo("failed outbox poller stop")
            assertThat(failedOutboxPollerState.isEnabled).isFalse()
        }
    }

    @Test
    @DisplayName("MySQL 조회는 재시도를 기다리는 행만 빼고 PENDING을 생성순으로 돌려준다")
    fun findReady_skipsOnlyRowsWaitingForRetry() {
        val waiting = pending("ready-1-waiting", "ready-room")
        waiting.increaseRetryCnt()
        val next = pending("ready-2-next", "ready-room")
        val failed = pending("ready-3-failed", "ready-room")
        failed.markFailed()
        val rows = listOf(waiting, next, failed)
        rows.forEach(repository::saveAndFlush)
        try {
            val retryDelay = Duration.ofSeconds(30)
            val now = Instant.now()

            assertThat(readyIds(10, now, retryDelay)).containsExactly("ready-2-next")
            assertThat(readyIds(1, now, retryDelay)).containsExactly("ready-2-next")
            assertThat(readyIds(10, now.plusSeconds(31), retryDelay)).containsExactly("ready-1-waiting", "ready-2-next")
        } finally {
            repository.deleteAll(rows)
        }
    }

    private fun readyIds(limit: Int, now: Instant, retryDelay: Duration): List<String> {
        return relayStore.findReady(OutboxDispatchType.GENERAL, limit, now, retryDelay).map { it.message.id }
    }

    @Test
    @DisplayName("GENERAL이 ACK를 기다리는 동안 BROADCAST 폴링을 시작한다")
    fun scheduling_canRunBroadcastWhileGeneralWaitsForAck() {
        val blockedOutboxService = mock(OutboxRelayUseCase::class.java)
        val policy = OutboxPollerProperties.Item(
            enabled = true,
            fixedDelayMs = 300,
            batchSize = 1000,
            maxRetryCnt = 21,
            retryDelayMs = 30_000L,
        )
        val poller = OutboxEventScheduler(
                blockedOutboxService, OutboxPollerProperties(general = policy, broadcast = policy)
        )
        val generalStarted = CountDownLatch(1)
        val releaseGeneral = CountDownLatch(1)
        val broadcastStarted = CountDownLatch(1)
        doAnswer {
            generalStarted.countDown()
            releaseGeneral.await()
            null
        }.`when`(blockedOutboxService).publishPending(OutboxDispatchType.GENERAL, 1000, 21, Duration.ofSeconds(30))
        doAnswer {
            broadcastStarted.countDown()
            null
        }.`when`(blockedOutboxService).publishPending(OutboxDispatchType.BROADCAST, 1000, 21, Duration.ofSeconds(30))

        val general = taskScheduler.schedule(poller::pollGeneral, Instant.now())
        try {
            assertThat(generalStarted.await(5, TimeUnit.SECONDS)).isTrue()
            taskScheduler.schedule(poller::pollBroadcast, Instant.now())

            assertThat(broadcastStarted.await(5, TimeUnit.SECONDS)).isTrue()
            assertThat(general.isDone).isFalse()
        } finally {
            releaseGeneral.countDown()
        }
        general.get(5, TimeUnit.SECONDS)
    }

    @Test
    @Disabled("Kafka 대량 발행과 브로커 중단 동작을 수동으로 확인할 때 실행한다")
    @DisplayName("1000건은 브로커에서 확인하고 브로커 중지 후에는 PUBLISHED로 기록하지 않는다")
    fun publishPending_waitsForBrokerAcknowledgement() {
        repository.saveAndFlush(pending("warmup", "room"))
        poll()

        val batch = List(1000) { i -> pending("batch-%04d".format(i), "room-${i % 100}") }
        repository.saveAllAndFlush(batch)

        val started = System.nanoTime()
        poll()
        val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
        System.out.printf("confirmed batch: keys=100 records=1000 pollMs=%d%n", elapsedMs)

        assertThat(repository.findAll()).hasSize(1001)
                .allSatisfy { row -> assertThat(row.status).isEqualTo(OutboxStatus.PUBLISHED) }
        assertBrokerRecords()

        KAFKA.stop()
        repository.saveAndFlush(pending("broker-down", "room"))

        val polling = CompletableFuture.runAsync(this::poll)
        assertThat(repository.findById("broker-down").orElseThrow().status).isEqualTo(OutboxStatus.PENDING)
        polling.get(20, TimeUnit.SECONDS)

        val failed = repository.findById("broker-down").orElseThrow()
        assertThat(failed.status).isEqualTo(OutboxStatus.PENDING)
        assertThat(failed.retryCnt).isEqualTo(1)

        poll()
        assertThat(repository.findById("broker-down").orElseThrow().retryCnt).isEqualTo(1)
    }

    private fun consumer() = KafkaConsumer(
        mapOf("bootstrap.servers" to KAFKA.bootstrapServers),
        StringDeserializer(),
        StringDeserializer(),
    )

    private fun assertBrokerRecords() {
        consumer().use { consumer ->
            val partition = TopicPartition(TOPIC, 0)
            consumer.assign(listOf(partition))
            consumer.seekToBeginning(listOf(partition))

            val eventIds = mutableListOf<String>()
            val deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos()
            while (eventIds.size < 1001 && System.nanoTime() < deadline) {
                val records = consumer.poll(Duration.ofMillis(250))
                records.forEach { record ->
                    assertThat(record.value()).isEqualTo("{}")
                    assertThat(record.headers().lastHeader("kafka_futureToken")).isNull()
                    assertThat(String(record.headers().lastHeader("__TypeId__").value(), StandardCharsets.UTF_8))
                            .isEqualTo("outbox-broker-test-event")
                    eventIds.add(String(record.headers().lastHeader("event_id").value(), StandardCharsets.UTF_8))
                }
            }

            assertThat(eventIds).hasSize(1001).doesNotHaveDuplicates()
            assertThat(eventIds.filter { id -> id.startsWith("batch-") && Integer.parseInt(id.substring(6)) % 100 == 0 })
                    .containsExactlyElementsOf(List(10) { i -> "batch-%04d".format(i * 100) })
        }
    }

    private fun poll() {
        outboxService.publishPending(OutboxDispatchType.GENERAL, 1000, 21, Duration.ofSeconds(30))
    }

    private fun pending(id: String, key: String): JpaOutbox {
        return JpaOutbox.ofPending(id, "outbox-test", "room", TOPIC, key, "{}",
                "outbox-broker-test-event", OutboxDomainType.CHAT, OutboxDispatchType.GENERAL)
    }
}
