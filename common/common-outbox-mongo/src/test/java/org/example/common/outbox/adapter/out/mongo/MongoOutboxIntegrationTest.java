package org.example.common.outbox.adapter.out.mongo;

import org.example.common.time.ClockService;
import org.example.common.outbox.application.port.out.ReadyOutbox;
import java.util.concurrent.atomic.AtomicReference;
import com.mongodb.client.MongoCollection;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import org.bson.Document;
import org.example.common.outbox.domain.OutboxDomainType;
import org.example.common.outbox.domain.event.AbstractOutboxEventList;
import org.example.common.outbox.domain.event.OutboxEnvelope;
import org.example.common.test.testcontainer.MongoDBTestContainer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.*;
import static org.example.common.outbox.domain.OutboxDispatchType.BROADCAST;

class MongoOutboxIntegrationTest {

    private MongoClient client;
    private MongoTemplate mongo;
    private MongoOutboxRelayAdapter store;
    private MongoOutboxAdapter writer;
    private TransactionTemplate tx;

    @BeforeEach
    void setup() {
        MongoDBTestContainer.container.start();
        client = MongoClients.create(MongoDBTestContainer.container.getReplicaSetUrl());
        mongo = new MongoTemplate(client, "relay_" + UUID.randomUUID());
        store = new MongoOutboxRelayAdapter(mongo.getCollection(MongoOutbox.COLLECTION));
        writer = new MongoOutboxAdapter(mongo, new ObjectMapper(), new ClockService());
        writer.ensureIndexes();
        tx = new TransactionTemplate(new MongoTransactionManager(mongo.getMongoDatabaseFactory()));
    }

    @AfterEach
    void close() {
        if (client != null) client.close();
    }

    @Test
    @DisplayName("이전 버전이 순번과 함께 남긴 문서부터 이어서 발행하고 토픽·키·이벤트 ID를 유지한다")
    void continuesLegacyStream() {
        Document stream = new Document("destination", "topic").append("key", "room");
        MongoCollection<Document> rows = mongo.getCollection("outbox");
        rows.insertOne(new Document("_id", "old").append("stream", stream).append("sequence", 8L)
                .append("transactionId", "tx").append("aggregateId", "id").append("eventType", "event.v1")
                .append("payload", "original").append("dispatch", "BROADCAST").append("active", true)
                .append("status", "PENDING").append("createdAt", new java.util.Date(0))
                .append("availableAt", new java.util.Date(0)).append("attempts", 0)
                .append("owner", "previous-poller"));

        tx.executeWithoutResult(status -> writer.saveAll(events("room")));
        Instant now = Instant.now();
        List<ReadyOutbox> ready = store.findReady(BROADCAST, 10, now, Duration.ZERO);
        assertThat(ready).hasSize(2);
        ReadyOutbox first = ready.get(0);
        assertThat(first.message().id()).isEqualTo("old");
        assertThat(first.message().payload()).isEqualTo("original");
        assertThat(store.markPublished(first)).isTrue();
        assertThat(rows.find(new Document("_id", "old")).first().getDate("publishedAt")).isNotNull();
        Document next = rows.find(new Document("_id", new Document("$ne", "old"))).first();
        assertThat(next).doesNotContainKey("sequence");
        assertThat(next.get("stream")).isEqualTo(stream);
        assertThat(next.getString("status")).isEqualTo("PENDING");
        assertThat(next.getString("dispatch")).isEqualTo("BROADCAST");
        assertThat(next.getDate("availableAt").toInstant()).isEqualTo(Instant.EPOCH);
        ReadyOutbox second = ready.get(1);
        assertThat(second.message().id()).isEqualTo(next.getString("_id"));
        assertThat(second.message().destination()).isEqualTo("topic");
        assertThat(second.message().partitionKey()).isEqualTo("room");
    }

    @Test
    @DisplayName("업무 트랜잭션이 커밋된 뒤(afterCommit)에 기록하면 커밋되지 않을 쓰기를 막고 실패한다")
    void rejectsWriteAfterCommit() {
        AtomicReference<Throwable> failure = new AtomicReference<>();
        tx.executeWithoutResult(status -> TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        failure.set(catchThrowable(() -> writer.saveAll(events("room"))));
                    }
                }));

        assertThat(failure.get()).isInstanceOf(IllegalStateException.class);
        assertThat(mongo.getCollection("outbox").countDocuments()).isZero();
    }

    @Test
    void rollbackIncludesBusinessDataAndEvents() {
        assertThatThrownBy(() -> writer.saveAll(events("room"))).isInstanceOf(IllegalStateException.class);
        tx.executeWithoutResult(status -> {
            mongo.execute("messages", collection -> collection.insertOne(new Document("id", 1)));
            writer.saveAll(events("room"));
            status.setRollbackOnly();
        });
        assertThat(mongo.getCollection("messages").countDocuments()).isZero();
        assertThat(mongo.getCollection("outbox").countDocuments()).isZero();
    }

    @Test
    @DisplayName("결과를 기록하지 못한 건은 바로 다시 나오고 완료 표시는 한 번만 된다")
    void unfinishedRowIsReadyAgainAndCompletedOnce() {
        tx.executeWithoutResult(status -> writer.saveAll(events("room")));
        Instant now = Instant.now();
        ReadyOutbox interrupted = store.findReady(BROADCAST, 10, now, Duration.ZERO).get(0);
        ReadyOutbox again = store.findReady(BROADCAST, 10, now, Duration.ZERO).get(0);
        assertThat(again).isEqualTo(interrupted);
        assertThat(store.markPublished(again)).isTrue();
        assertThat(store.markPublished(interrupted)).isFalse();
        assertThat(store.recordFailure(interrupted, 1, now)).isFalse();
        assertThat(mongo.getCollection("outbox").find(new Document("_id", again.message().id())).first().getString("status"))
                .isEqualTo("PUBLISHED");
        assertThat(store.findReady(BROADCAST, 10, now, Duration.ZERO)).isEmpty();
    }

    @Test
    @DisplayName("재시도를 기다리는 건은 같은 키를 막고, FAILED가 되면 건너뛰며, 복구하면 다시 보낸다")
    void waitingHeadBlocksItsKeyButFailedHeadIsSkippedUntilRequeued() {
        tx.executeWithoutResult(status -> writer.saveAll(AbstractOutboxEventList.of(Events::new,
                envelope("a", "one"), envelope("b", "one"), envelope("c", "two"))));
        Instant now = Instant.now();
        ReadyOutbox first = ready("a", now);
        assertThat(store.recordFailure(first, 2, now.plusSeconds(2))).isFalse();
        assertThat(readyAggregates(now)).containsExactly("c");

        ReadyOutbox retry = ready("a", now.plusSeconds(3));
        assertThat(retry.attempts()).isEqualTo(1);
        assertThat(store.recordFailure(retry, 2, now.plusSeconds(60))).isTrue();
        assertThat(readyAggregates(now)).containsExactlyInAnyOrder("b", "c");

        store.requeueFailed(1);
        assertThat(readyAggregates(now)).containsExactlyInAnyOrder("a", "b", "c").containsSubsequence("a", "b");
        assertThat(ready("a", now).message()).isEqualTo(first.message());
    }

    @Test
    @DisplayName("키가 겹치는 두 트랜잭션이 동시에 열려 있어도 둘 다 커밋된다")
    void overlappingKeysDoNotConflict() {
        tx.executeWithoutResult(outer -> {
            writer.saveAll(AbstractOutboxEventList.of(Events::new, envelope("first", "shared"), envelope("first", "user-1")));
            CompletableFuture.runAsync(() -> tx.executeWithoutResult(inner -> writer.saveAll(
                    AbstractOutboxEventList.of(Events::new, envelope("second", "shared"), envelope("second", "user-2"))))).join();
        });

        assertThat(readyAggregates(Instant.now())).containsExactlyInAnyOrder("first", "first", "second", "second");
    }

    @Test
    @DisplayName("키마다 앞 건부터 고르게 담아 한 키가 배치를 다 차지하지 않는다")
    void sharesBatchAcrossKeys() {
        tx.executeWithoutResult(status -> writer.saveAll(AbstractOutboxEventList.of(Events::new,
                envelope("busy-1", "busy"), envelope("busy-2", "busy"), envelope("busy-3", "busy"), envelope("quiet-1", "quiet"))));

        List<ReadyOutbox> ready = store.findReady(BROADCAST, 3, Instant.now(), Duration.ZERO);

        assertThat(ready).filteredOn(row -> row.stream().partitionKey().equals("quiet")).hasSize(1);
        List<String> busy = ready.stream().filter(row -> row.stream().partitionKey().equals("busy"))
                .map(this::aggregateOf)
                .toList();
        assertThat(busy).containsExactly("busy-1", "busy-2");
    }

    @Test
    @DisplayName("뒤 건이 재시도를 기다리면 그 건부터 멈춘다")
    void stopsAtWaitingRowInTheMiddle() {
        tx.executeWithoutResult(status -> writer.saveAll(AbstractOutboxEventList.of(Events::new,
                envelope("first", "room"), envelope("waiting", "room"), envelope("last", "room"))));
        Instant now = Instant.now();
        mongo.getCollection("outbox").updateOne(new Document("aggregateId", "waiting"),
                new Document("$set", new Document("availableAt", java.util.Date.from(now.plusSeconds(30)))));

        assertThat(store.findReady(BROADCAST, 10, now, Duration.ZERO)).hasSize(1);
        assertThat(store.findReady(BROADCAST, 10, now.plusSeconds(31), Duration.ZERO)).hasSize(3);
    }

    @Test
    @DisplayName("실패 재등록은 같은 컬렉션의 DLQ 문서를 건드리지 않는다")
    void requeueFailedSkipsDlqDocuments() {
        mongo.getCollection("outbox").insertOne(new Document("_id", "dlq").append("dispatch", "DLQ")
                .append("status", "FAILED").append("availableAt", new java.util.Date(0)));

        store.requeueFailed(10);

        assertThat(mongo.getCollection("outbox").find(new Document("_id", "dlq")).first().getString("status"))
                .isEqualTo("FAILED");
    }

    @Test
    @DisplayName("한 목록 안의 같은 키 이벤트는 목록 순서대로 나온다")
    void keepsListOrderWithinStream() {
        tx.executeWithoutResult(status -> writer.saveAll(AbstractOutboxEventList.of(Events::new,
                envelope("first", "a"), envelope("second", "a"), envelope("third", "a"))));

        assertThat(readyAggregates(Instant.now())).containsExactly("first", "second", "third");
    }

    private ReadyOutbox ready(String aggregateId, Instant now) {
        return store.findReady(BROADCAST, 10, now, Duration.ZERO).stream()
                .filter(row -> aggregateOf(row).equals(aggregateId))
                .findFirst().orElseThrow();
    }

    private List<String> readyAggregates(Instant now) {
        return store.findReady(BROADCAST, 10, now, Duration.ZERO).stream().map(this::aggregateOf).toList();
    }

    private String aggregateOf(ReadyOutbox row) {
        return mongo.getCollection("outbox").find(new Document("_id", row.message().id())).first().getString("aggregateId");
    }

    private static OutboxEnvelope<String> envelope(String aggregateId, String key) {
        return new OutboxEnvelope<>("body", "event.v1", "topic", aggregateId, key, BROADCAST, OutboxDomainType.CHAT);
    }

    private Events events(String key) {
        return AbstractOutboxEventList.of(Events::new,
                new OutboxEnvelope<>("body", "event.v1", "topic", "id", key, BROADCAST, OutboxDomainType.CHAT));
    }

    private static class Events extends AbstractOutboxEventList {
    }
}
