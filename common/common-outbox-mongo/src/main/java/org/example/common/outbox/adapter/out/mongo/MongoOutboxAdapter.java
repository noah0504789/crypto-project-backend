package org.example.common.outbox.adapter.out.mongo;

import org.example.common.mongo.exception.MongoTransientFailures;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mongodb.client.MongoCollection;
import org.bson.Document;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.example.common.outbox.application.port.out.OutboxPersistencePort;
import org.example.common.outbox.exception.TemporaryOutboxPersistenceException;
import org.example.common.time.Clock;
import org.example.common.outbox.domain.event.AbstractOutboxEvent;
import org.example.common.outbox.domain.event.AbstractOutboxEventList;
import org.example.common.outbox.exception.OutboxPersistenceException;
import org.springframework.data.mongodb.MongoDatabaseUtils;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static com.mongodb.client.model.Sorts.ascending;

@Component
@RequiredArgsConstructor
public class MongoOutboxAdapter implements OutboxPersistencePort {

    private final MongoTemplate mongo;
    private final ObjectMapper mapper;
    private final Clock clock;

    @PostConstruct
    public void ensureIndexes() {
        MongoCollection<Document> rows = mongo.getCollection(MongoOutbox.COLLECTION);
        rows.createIndex(ascending("dispatch", "status", "stream", "createdAt", "_id", "availableAt"));
        rows.createIndex(ascending("status", "availableAt", "_id"));
    }

    @Override
    public void saveAll(AbstractOutboxEventList list) {
        // afterCommit 에서는 자원이 아직 묶여 있어도 세션 트랜잭션은 끝났다. 그 상태로 쓰면 커밋되지 않으므로 막는다.
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || !TransactionSynchronizationManager.hasResource(mongo.getMongoDatabaseFactory())
                || !MongoDatabaseUtils.isTransactionActive(mongo.getMongoDatabaseFactory())) {
            throw new IllegalStateException("Mongo outbox requires an active business Mongo transaction");
        }
        List<? extends AbstractOutboxEvent> events = list.getEventList();
        if (events.isEmpty()) {
            return;
        }
        List<String> payloads = new ArrayList<>();
        for (AbstractOutboxEvent event : events) {
            payloads.add(serialize(event, list.getTxId()));
        }
        try {
            Instant now = clock.now();
            List<MongoOutbox> rows = new ArrayList<>();
            for (int i = 0; i < events.size(); i++) {
                AbstractOutboxEvent event = events.get(i);
                rows.add(MongoOutbox.pending(event, list.getTxId(), payloads.get(i), streamOf(event), now));
            }
            mongo.execute(db -> db.getCollection(MongoOutbox.COLLECTION, MongoOutbox.class).insertMany(rows));
        } catch (RuntimeException e) {
            String message = "failed to save outbox events. txId=" + list.getTxId();
            throw MongoTransientFailures.isTransient(e)
                    ? new TemporaryOutboxPersistenceException(message, e)
                    : new OutboxPersistenceException(message, e);
        }
    }

    private static MongoOutbox.Stream streamOf(AbstractOutboxEvent event) {
        return new MongoOutbox.Stream(event.getAggregateType(), event.getPartitionKey());
    }

    private String serialize(AbstractOutboxEvent event, String transactionId) {
        try {
            return mapper.writeValueAsString(event);
        } catch (JsonProcessingException e) {
            throw new OutboxPersistenceException("Outbox serialization failed: " + transactionId, e);
        }
    }
}
