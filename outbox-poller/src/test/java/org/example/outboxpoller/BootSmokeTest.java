package org.example.outboxpoller;

import org.bson.Document;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoClient;
import org.example.common.outbox.adapter.out.JpaOutbox;
import org.example.common.outbox.adapter.out.JpaOutboxRelayAdapter;
import org.example.common.outbox.adapter.out.JpaOutboxRepository;
import org.example.common.outbox.application.port.in.OutboxRelayUseCase;
import org.example.common.outbox.domain.OutboxDispatchType;
import org.example.common.outbox.domain.OutboxDomainType;
import org.example.common.outbox.domain.OutboxStatus;
import org.example.common.test.testcontainer.KafkaTestContainer;
import org.example.common.test.testcontainer.MongoDBTestContainer;
import org.example.common.outbox.adapter.out.mongo.MongoOutbox;
import org.example.common.dlq.adapter.out.mongo.MongoDlq;
import org.example.common.dlq.domain.DlqStatus;
import com.mongodb.client.MongoClients;
import static com.mongodb.client.model.Filters.eq;
import org.example.common.test.testcontainer.ReadWriteMysqlTestContainerInitializer;
import org.example.outboxpoller.outbox.OutboxEventScheduler;
import org.example.outboxpoller.outbox.OutboxPollerProperties;
import org.example.outboxpoller.outbox.failed.FailedOutboxPollerState;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

@Testcontainers
@DirtiesContext
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.sql.init.mode=never",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "poller.outbox.general.enabled=false",
        "poller.outbox.broadcast.enabled=true",
        "poller.dlq.enabled=true",
        "poller.dlq.fixed-delay-ms=300",
        "poller.outbox-failed.fixed-delay-ms=100",
        "spring.cloud.stream.kafka.binder.producer-properties[request.timeout.ms]=1500",
        "spring.cloud.stream.kafka.binder.producer-properties[delivery.timeout.ms]=6000"
})
@ContextConfiguration(initializers = ReadWriteMysqlTestContainerInitializer.class)
class BootSmokeTest {

    private static final String TOPIC = "outbox-broker-test";

    @Container
    private static final KafkaTestContainer KAFKA = new KafkaTestContainer();

    @Container
    private static final MongoDBTestContainer MONGO = new MongoDBTestContainer();

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private OutboxRelayUseCase outboxService;

    @Autowired
    private JpaOutboxRepository repository;

    @Autowired
    private JpaOutboxRelayAdapter relayStore;

    @Autowired
    private TaskScheduler taskScheduler;

    @Autowired
    private FailedOutboxPollerState failedOutboxPollerState;

    @DynamicPropertySource
    static void kafkaProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.cloud.stream.kafka.binder.brokers", KAFKA::getBootstrapServers);
        registry.add("spring.data.mongodb.uri", () -> MONGO.getReplicaSetUrl("admin"));
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    }

    @Test
    @DisplayName("MongoDB 방송과 DLQ가 실제 Kafka에 전달된 뒤 발행 완료된다")
    void relaysMongoEventsAndDeadLetters() {
        String topic = "outbox-mongo-test";
        try (MongoClient client = MongoClients.create(MONGO.getReplicaSetUrl("chat"));
             KafkaConsumer<String, String> consumer = new KafkaConsumer<>(Map.of("bootstrap.servers", KAFKA.getBootstrapServers()),
                     new StringDeserializer(), new StringDeserializer())) {
            MongoCollection<Document> rows = client.getDatabase("chat").getCollection("outbox");
            rows.withDocumentClass(MongoOutbox.class).insertOne(new MongoOutbox("broadcast", "tx", "broadcast.v1",
                    "id", new MongoOutbox.Stream(topic, "room"), OutboxDispatchType.BROADCAST,
                    "{}", Instant.now(), Instant.EPOCH, 0, true, OutboxStatus.PENDING, null));
            rows.withDocumentClass(MongoDlq.class).insertOne(new MongoDlq("retry", "tx", "retry.v1", "room",
                    topic, OutboxDomainType.CHAT, "id", "error", "{}", Instant.now(), Instant.EPOCH,
                    "DLQ", DlqStatus.PENDING));
            await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                    assertThat(rows.countDocuments(eq("status", "PUBLISHED"))).isEqualTo(2));
            List<TopicPartition> partitions = consumer.partitionsFor(topic).stream()
                    .map(partition -> new TopicPartition(topic, partition.partition())).toList();
            consumer.assign(partitions);
            consumer.seekToBeginning(partitions);
            List<String> types = new ArrayList<>();
            await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
                consumer.poll(Duration.ofMillis(250)).forEach(record -> types.add(
                        new String(record.headers().lastHeader("__TypeId__").value(), StandardCharsets.UTF_8)));
                assertThat(types).contains("broadcast.v1", "retry.v1");
            });
        }
    }

    @Test
    @DisplayName("ApplicationContext가 정상 부팅된다")
    void contextLoads() {
        var response = restTemplate.getForEntity("/actuator/health/liveness", Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsEntry("status", "UP");
    }

    @Test
    @DisplayName("FAILED 복구 API로 비활성 상태의 폴러를 켜고 끈다")
    void failedOutboxPoller_canBeStartedAndStoppedOverHttp() {
        assertThat(failedOutboxPollerState.isEnabled()).isFalse();
        JpaOutbox failed = pending("failed-test", "failed-control");
        failed.increaseRetryCnt();
        failed.markFailed();
        repository.saveAndFlush(failed);

        try {
            var start = restTemplate.exchange(
                    "/failed-outbox-poller/start", HttpMethod.PUT, HttpEntity.EMPTY, String.class
            );
            assertThat(start.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(start.getBody()).isEqualTo("failed outbox poller start");
            assertThat(failedOutboxPollerState.isEnabled()).isTrue();
            await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
                JpaOutbox requeued = repository.findById(failed.getId()).orElseThrow();
                assertThat(requeued.getStatus()).isEqualTo(OutboxStatus.PENDING);
                assertThat(requeued.getRetryCnt()).isZero();
            });
        } finally {
            var stop = restTemplate.exchange(
                    "/failed-outbox-poller/stop", HttpMethod.PUT, HttpEntity.EMPTY, String.class
            );
            repository.deleteById(failed.getId());
            assertThat(stop.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(stop.getBody()).isEqualTo("failed outbox poller stop");
            assertThat(failedOutboxPollerState.isEnabled()).isFalse();
        }
    }

    @Test
    @DisplayName("MySQL 조회는 재시도를 기다리는 행만 빼고 PENDING을 생성순으로 돌려준다")
    void findReady_skipsOnlyRowsWaitingForRetry() {
        JpaOutbox waiting = pending("ready-1-waiting", "ready-room");
        waiting.increaseRetryCnt();
        JpaOutbox next = pending("ready-2-next", "ready-room");
        JpaOutbox failed = pending("ready-3-failed", "ready-room");
        failed.markFailed();
        List<JpaOutbox> rows = List.of(waiting, next, failed);
        rows.forEach(repository::saveAndFlush);
        try {
            Duration retryDelay = Duration.ofSeconds(30);
            Instant now = Instant.now();

            assertThat(readyIds(10, now, retryDelay)).containsExactly("ready-2-next");
            assertThat(readyIds(1, now, retryDelay)).containsExactly("ready-2-next");
            assertThat(readyIds(10, now.plusSeconds(31), retryDelay)).containsExactly("ready-1-waiting", "ready-2-next");
        } finally {
            repository.deleteAll(rows);
        }
    }

    private List<String> readyIds(int limit, Instant now, Duration retryDelay) {
        return relayStore.findReady(OutboxDispatchType.GENERAL, limit, now, retryDelay).stream()
                .map(row -> row.message().id()).toList();
    }

    @Test
    @DisplayName("GENERAL이 ACK를 기다리는 동안 BROADCAST 폴링을 시작한다")
    void scheduling_canRunBroadcastWhileGeneralWaitsForAck() throws Exception {
        OutboxRelayUseCase blockedOutboxService = mock(OutboxRelayUseCase.class);
        OutboxPollerProperties.Item policy = new OutboxPollerProperties.Item(true, 300, 1000, 21, 30_000L);
        OutboxEventScheduler poller = new OutboxEventScheduler(
                blockedOutboxService, new OutboxPollerProperties(policy, policy)
        );
        CountDownLatch generalStarted = new CountDownLatch(1);
        CountDownLatch releaseGeneral = new CountDownLatch(1);
        CountDownLatch broadcastStarted = new CountDownLatch(1);
        doAnswer(invocation -> {
            generalStarted.countDown();
            releaseGeneral.await();
            return null;
        }).when(blockedOutboxService).publishPending(OutboxDispatchType.GENERAL, 1000, 21, Duration.ofSeconds(30));
        doAnswer(invocation -> {
            broadcastStarted.countDown();
            return null;
        }).when(blockedOutboxService).publishPending(OutboxDispatchType.BROADCAST, 1000, 21, Duration.ofSeconds(30));

        var general = taskScheduler.schedule(poller::pollGeneral, Instant.now());
        try {
            assertThat(generalStarted.await(5, TimeUnit.SECONDS)).isTrue();
            taskScheduler.schedule(poller::pollBroadcast, Instant.now());

            assertThat(broadcastStarted.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(general.isDone()).isFalse();
        } finally {
            releaseGeneral.countDown();
        }
        general.get(5, TimeUnit.SECONDS);
    }

    @Test
    @Disabled("Kafka 대량 발행과 브로커 중단 동작을 수동으로 확인할 때 실행한다")
    @DisplayName("1000건은 브로커에서 확인하고 브로커 중지 후에는 PUBLISHED로 기록하지 않는다")
    void publishPending_waitsForBrokerAcknowledgement() throws Exception {
        repository.saveAndFlush(pending("warmup", "room"));
        poll();

        List<JpaOutbox> batch = IntStream.range(0, 1000)
                .mapToObj(i -> pending("batch-%04d".formatted(i), "room-" + i % 100))
                .toList();
        repository.saveAllAndFlush(batch);

        long started = System.nanoTime();
        poll();
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
        System.out.printf("confirmed batch: keys=100 records=1000 pollMs=%d%n", elapsedMs);

        assertThat(repository.findAll()).hasSize(1001)
                .allSatisfy(row -> assertThat(row.getStatus()).isEqualTo(OutboxStatus.PUBLISHED));
        assertBrokerRecords();

        KAFKA.stop();
        repository.saveAndFlush(pending("broker-down", "room"));

        CompletableFuture<Void> poll = CompletableFuture.runAsync(this::poll);
        assertThat(repository.findById("broker-down").orElseThrow().getStatus()).isEqualTo(OutboxStatus.PENDING);
        poll.get(20, TimeUnit.SECONDS);

        JpaOutbox failed = repository.findById("broker-down").orElseThrow();
        assertThat(failed.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(failed.getRetryCnt()).isEqualTo(1);

        poll();
        assertThat(repository.findById("broker-down").orElseThrow().getRetryCnt()).isEqualTo(1);
    }

    private void assertBrokerRecords() {
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(Map.of(
                "bootstrap.servers", KAFKA.getBootstrapServers()
        ), new StringDeserializer(), new StringDeserializer())) {
            TopicPartition partition = new TopicPartition(TOPIC, 0);
            consumer.assign(List.of(partition));
            consumer.seekToBeginning(List.of(partition));

            List<String> eventIds = new ArrayList<>();
            long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
            while (eventIds.size() < 1001 && System.nanoTime() < deadline) {
                ConsumerRecords<String, String> records = consumer.poll(Duration.ofMillis(250));
                records.forEach(record -> {
                    assertThat(record.value()).isEqualTo("{}");
                    assertThat(record.headers().lastHeader("kafka_futureToken")).isNull();
                    assertThat(new String(record.headers().lastHeader("__TypeId__").value(), StandardCharsets.UTF_8))
                            .isEqualTo("outbox-broker-test-event");
                    eventIds.add(new String(record.headers().lastHeader("event_id").value(), StandardCharsets.UTF_8));
                });
            }

            assertThat(eventIds).hasSize(1001).doesNotHaveDuplicates();
            assertThat(eventIds.stream().filter(id -> id.startsWith("batch-") && Integer.parseInt(id.substring(6)) % 100 == 0))
                    .containsExactlyElementsOf(IntStream.range(0, 10).mapToObj(i -> "batch-%04d".formatted(i * 100)).toList());
        }
    }

    private void poll() {
        outboxService.publishPending(OutboxDispatchType.GENERAL, 1000, 21, Duration.ofSeconds(30));
    }

    private JpaOutbox pending(String id, String key) {
        return JpaOutbox.ofPending(id, "outbox-test", "room", TOPIC, key, "{}",
                "outbox-broker-test-event", OutboxDomainType.CHAT, OutboxDispatchType.GENERAL);
    }
}
