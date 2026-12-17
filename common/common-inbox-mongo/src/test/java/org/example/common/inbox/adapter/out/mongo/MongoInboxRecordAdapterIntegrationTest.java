package org.example.common.inbox.adapter.out.mongo;

import org.example.common.time.ClockService;
import org.example.common.outbox.adapter.out.mongo.MongoOutboxAdapter;
import org.example.common.outbox.adapter.out.mongo.MongoOutbox;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import org.example.common.inbox.exception.DuplicateInboxException;
import org.example.common.outbox.domain.OutboxDispatchType;
import org.example.common.outbox.domain.OutboxDomainType;
import org.example.common.outbox.domain.event.AbstractOutboxEventList;
import org.example.common.outbox.domain.event.OutboxEnvelope;
import org.example.common.test.testcontainer.MongoDBTestContainer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MongoInboxRecordAdapterIntegrationTest {

    private MongoClient client;
    private MongoTemplate mongo;
    private MongoInboxRecordAdapter inbox;
    private MongoOutboxAdapter outbox;
    private TransactionTemplate tx;

    @BeforeEach
    void setUp() {
        MongoDBTestContainer.container.start();
        client = MongoClients.create(MongoDBTestContainer.container.getReplicaSetUrl());
        mongo = new MongoTemplate(client, "inbox_" + UUID.randomUUID());
        mongo.createCollection(MongoInboxRecordAdapter.COLLECTION);
        mongo.createCollection(MongoOutbox.COLLECTION);
        inbox = new MongoInboxRecordAdapter(mongo);
        outbox = new MongoOutboxAdapter(mongo, new ObjectMapper(), new ClockService());
        tx = new TransactionTemplate(new MongoTransactionManager(mongo.getMongoDatabaseFactory()));
    }

    @AfterEach
    void tearDown() {
        if (client != null) {
            client.close();
        }
    }

    @Test
    @DisplayName("같은 소비자가 같은 이벤트를 다시 기록하면 중복 예외를 내고 그 트랜잭션의 발행 기록도 남기지 않는다")
    void duplicateEventRollsBackWithOutbox() {
        tx.executeWithoutResult(status -> {
            inbox.record("notification", "event-1");
            outbox.saveAll(events());
        });

        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            inbox.record("notification", "event-1");
            outbox.saveAll(events());
        })).isInstanceOf(DuplicateInboxException.class);

        assertThat(mongo.getCollection(MongoInboxRecordAdapter.COLLECTION).countDocuments()).isEqualTo(1);
        assertThat(mongo.getCollection(MongoOutbox.COLLECTION).countDocuments()).isEqualTo(1);
    }

    @Test
    @DisplayName("업무 트랜잭션이 롤백되면 중복 방지 기록도 남지 않아 재전달 때 다시 처리된다")
    void rollbackDiscardsInboxRecord() {
        tx.executeWithoutResult(status -> {
            inbox.record("notification", "event-1");
            status.setRollbackOnly();
        });

        assertThat(mongo.getCollection(MongoInboxRecordAdapter.COLLECTION).countDocuments()).isZero();
    }

    @Test
    @DisplayName("업무 트랜잭션 밖에서는 기록을 거부한다")
    void rejectsRecordWithoutTransaction() {
        assertThatThrownBy(() -> inbox.record("notification", "event-1")).isInstanceOf(IllegalStateException.class);
    }

    private static Events events() {
        return AbstractOutboxEventList.of(Events::new, new OutboxEnvelope<>(
                "body", "event.v1", "topic", "id", "key", OutboxDispatchType.GENERAL, OutboxDomainType.NOTIFICATION));
    }

    private static class Events extends AbstractOutboxEventList {
    }
}
