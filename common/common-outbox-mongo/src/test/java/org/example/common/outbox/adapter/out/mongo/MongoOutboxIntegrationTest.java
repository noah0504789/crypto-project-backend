package org.example.common.outbox.adapter.out.mongo;

import org.example.common.time.ClockService;
import org.example.common.outbox.application.port.out.ClaimedOutbox;
import org.example.common.outbox.application.port.out.OutboxStream;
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
import java.util.UUID;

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
    @DisplayName("기존 BSON 순번과 문서를 이어서 발행하고 토픽·키·이벤트 ID를 유지한다")
    void continuesLegacyStream() {
        Document stream = new Document("destination", "topic").append("key", "room");
        mongo.getCollection("outbox_sequence").insertOne(new Document("_id", stream).append("sequence", 8L));
        MongoCollection<Document> rows = mongo.getCollection("outbox");
        rows.insertOne(new Document("_id", "old").append("stream", stream).append("sequence", 8L)
                .append("transactionId", "tx").append("aggregateId", "id").append("eventType", "event.v1")
                .append("payload", "original").append("dispatch", "BROADCAST").append("active", true)
                .append("status", "PENDING").append("createdAt", new java.util.Date(0))
                .append("availableAt", new java.util.Date(0)).append("attempts", 0)
                .append("owner", "previous-poller"));

        tx.executeWithoutResult(status -> writer.saveAll(events("room")));
        Instant now = Instant.now();
        ClaimedOutbox first = store.claim(BROADCAST, new OutboxStream("topic", "room"), now, Duration.ZERO);
        assertThat(first.message().id()).isEqualTo("old");
        assertThat(first.message().payload()).isEqualTo("original");
        assertThat(store.markPublished(first)).isTrue();
        assertThat(rows.find(new Document("_id", "old")).first().getDate("publishedAt")).isNotNull();
        Document next = rows.find(new Document("sequence", 9L)).first();
        assertThat(next.get("stream")).isEqualTo(stream);
        assertThat(next.getString("status")).isEqualTo("PENDING");
        assertThat(next.getString("dispatch")).isEqualTo("BROADCAST");
        assertThat(next.getDate("availableAt").toInstant()).isEqualTo(Instant.EPOCH);
        ClaimedOutbox second = store.claim(BROADCAST, new OutboxStream("topic", "room"), now, Duration.ZERO);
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
        assertThat(mongo.getCollection("outbox_sequence").countDocuments()).isZero();
    }

    @Test
    @DisplayName("결과를 기록하지 못한 건은 바로 다시 나오고 완료 표시는 한 번만 된다")
    void unfinishedRowIsClaimedAgainAndCompletedOnce() {
        tx.executeWithoutResult(status -> writer.saveAll(events("room")));
        Instant now = Instant.now();
        OutboxStream key = store.readyStreams(BROADCAST, 10, now, Duration.ZERO).get(0);
        ClaimedOutbox interrupted = store.claim(BROADCAST, key, now, Duration.ZERO);
        assertThat(store.readyStreams(BROADCAST, 10, now, Duration.ZERO)).containsExactly(key);
        ClaimedOutbox again = store.claim(BROADCAST, key, now, Duration.ZERO);
        assertThat(again).isEqualTo(interrupted);
        assertThat(store.markPublished(again)).isTrue();
        assertThat(store.markPublished(interrupted)).isFalse();
        store.recordFailure(interrupted, 1, now);
        assertThat(mongo.getCollection("outbox").find(new Document("_id", again.message().id())).first().getString("status"))
                .isEqualTo("PUBLISHED");
        assertThat(store.readyStreams(BROADCAST, 10, now, Duration.ZERO)).isEmpty();
    }

    @Test
    void failedHeadBlocksOnlyItsOwnKeyUntilRequeued() {
        tx.executeWithoutResult(status -> {
            writer.saveAll(events("one"));
            writer.saveAll(events("one"));
        });
        Instant now = Instant.now();
        OutboxStream key = store.readyStreams(BROADCAST, 10, now, Duration.ZERO).get(0);
        ClaimedOutbox first = store.claim(BROADCAST, key, now, Duration.ZERO);
        store.recordFailure(first, 2, now.plusSeconds(2));
        assertThat(store.readyStreams(BROADCAST, 10, now, Duration.ZERO)).isEmpty();
        assertThat(store.claim(BROADCAST, key, now, Duration.ZERO)).isNull();
        ClaimedOutbox retry = store.claim(BROADCAST, key, now.plusSeconds(3), Duration.ZERO);
        store.recordFailure(retry, 2, now);
        tx.executeWithoutResult(status -> writer.saveAll(events("two")));
        assertThat(store.readyStreams(BROADCAST, 10, now, Duration.ZERO)).extracting(OutboxStream::partitionKey).containsExactly("two");
        store.requeueFailed(1);
        ClaimedOutbox recovered = store.claim(BROADCAST, key, now, Duration.ZERO);
        assertThat(recovered.message()).isEqualTo(first.message());
        assertThat(store.markPublished(recovered)).isTrue();
        assertThat(store.claim(BROADCAST, key, now, Duration.ZERO).message().id()).isNotEqualTo(first.message().id());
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
    @DisplayName("한 목록 안의 같은 키 이벤트는 목록 순서대로 이어지는 순번을 받고, 다른 키와는 따로 센다")
    void assignsSequencesPerStreamInListOrder() {
        tx.executeWithoutResult(status -> writer.saveAll(AbstractOutboxEventList.of(Events::new,
                envelope("first", "a"), envelope("second", "b"), envelope("third", "a"))));
        tx.executeWithoutResult(status -> writer.saveAll(events("a")));

        MongoCollection<Document> rows = mongo.getCollection("outbox");
        assertThat(rows.find(new Document("aggregateId", "first")).first().getLong("sequence")).isEqualTo(1L);
        assertThat(rows.find(new Document("aggregateId", "third")).first().getLong("sequence")).isEqualTo(2L);
        assertThat(rows.find(new Document("aggregateId", "second")).first().getLong("sequence")).isEqualTo(1L);
        assertThat(rows.find(new Document("aggregateId", "id")).first().getLong("sequence")).isEqualTo(3L);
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
