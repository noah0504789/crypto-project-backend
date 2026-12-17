package org.example.common.outbox.adapter.out.mongo;

import org.example.common.mongo.exception.MongoTransientFailures;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mongodb.client.MongoCollection;
import org.bson.Document;
import com.mongodb.client.model.BulkWriteOptions;
import com.mongodb.client.model.UpdateOneModel;
import com.mongodb.client.model.UpdateOptions;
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

import static com.mongodb.client.model.Filters.eq;
import static com.mongodb.client.model.Sorts.ascending;
import static com.mongodb.client.model.Filters.in;
import static com.mongodb.client.model.Updates.inc;

@Component
@RequiredArgsConstructor
public class MongoOutboxAdapter implements OutboxPersistencePort {

    private final MongoTemplate mongo;
    private final ObjectMapper mapper;
    private final Clock clock;

    @PostConstruct
    public void ensureIndexes() {
        MongoCollection<Document> rows = mongo.getCollection(MongoOutbox.COLLECTION);
        rows.createIndex(ascending("dispatch", "active", "stream", "sequence"));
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
            Map<MongoOutbox.Stream, Long> counts = new LinkedHashMap<>();
            events.forEach(event -> counts.merge(streamOf(event), 1L, Long::sum));
            Map<MongoOutbox.Stream, Long> next = reserveSequences(counts);

            Instant now = clock.now();
            List<MongoOutbox> rows = new ArrayList<>();
            for (int i = 0; i < events.size(); i++) {
                AbstractOutboxEvent event = events.get(i);
                MongoOutbox.Stream stream = streamOf(event);
                long sequence = next.merge(stream, 1L, Long::sum) - 1;
                rows.add(MongoOutbox.pending(event, list.getTxId(), payloads.get(i), stream, sequence, now));
            }
            mongo.execute(db -> db.getCollection(MongoOutbox.COLLECTION, MongoOutbox.class).insertMany(rows));
        } catch (RuntimeException e) {
            String message = "failed to save outbox events. txId=" + list.getTxId();
            throw MongoTransientFailures.isTransient(e)
                    ? new TemporaryOutboxPersistenceException(message, e)
                    : new OutboxPersistenceException(message, e);
        }
    }

    // A producer's clock or ULID cannot order concurrent commits across instances.
    // 키마다 왕복하지 않고 한 번에 올린다. 같은 키를 올린 다른 트랜잭션은 커밋 전까지 쓰기 충돌로 막혀 순번이 커밋 순서를 따른다.
    private Map<MongoOutbox.Stream, Long> reserveSequences(Map<MongoOutbox.Stream, Long> counts) {
        List<UpdateOneModel<MongoOutboxSequence>> increments = counts.entrySet().stream()
                .map(entry -> new UpdateOneModel<MongoOutboxSequence>(
                        eq("_id", entry.getKey()), inc("sequence", entry.getValue()), new UpdateOptions().upsert(true)))
                .toList();
        Map<MongoOutbox.Stream, Long> first = new HashMap<>();
        mongo.execute(db -> {
            MongoCollection<MongoOutboxSequence> sequences =
                    db.getCollection(MongoOutboxSequence.COLLECTION, MongoOutboxSequence.class);
            sequences.bulkWrite(increments, new BulkWriteOptions().ordered(false));
            sequences.find(in("_id", counts.keySet())).forEach(counter ->
                    first.put(counter.stream(), counter.sequence() - counts.get(counter.stream()) + 1));
            return first;
        });
        return first;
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
