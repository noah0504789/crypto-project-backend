package org.example.common.dlq.adapter.out.mongo;

import org.example.common.dlq.application.port.out.DlqPersistencePort;
import org.example.common.dlq.exception.TemporaryDlqPersistenceException;
import org.example.common.outbox.adapter.out.mongo.MongoTransientFailures;
import java.util.List;
import java.util.ArrayList;
import java.time.Instant;
import org.example.common.dlq.exception.DlqPersistenceException;
import org.example.common.dlq.domain.event.AbstractDlqEventList;
import org.example.common.dlq.domain.event.AbstractDlqEvent;
import jakarta.annotation.PostConstruct;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.common.outbox.adapter.out.mongo.MongoOutbox;
import org.example.common.time.Clock;
import com.mongodb.client.MongoCollection;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;

import static com.mongodb.client.model.Sorts.ascending;
import static com.mongodb.client.model.Filters.and;
import static com.mongodb.client.model.Filters.eq;
import static com.mongodb.client.model.Filters.ne;
import static com.mongodb.client.model.Updates.combine;
import static com.mongodb.client.model.Updates.set;
import static com.mongodb.client.model.Updates.unset;
import static org.example.common.dlq.domain.DlqStatus.COMPLETED;
import static org.example.common.dlq.domain.DlqStatus.CONSUME_FAILED;

/** DLQ 문서를 같은 MongoDB 의 outbox 컬렉션에 dispatch=DLQ 로 기록하고 재처리 결과를 남긴다(JPA 의 JpaDlqAdapter 대응). */
@Component
public class MongoDlqAdapter implements DlqPersistencePort {

    private final MongoCollection<MongoDlq> rows;
    private final ObjectMapper mapper;
    private final Clock clock;

    public MongoDlqAdapter(MongoTemplate mongo, ObjectMapper mapper, Clock clock) {
        this.rows = mongo.getCollection(MongoOutbox.COLLECTION).withDocumentClass(MongoDlq.class);
        this.mapper = mapper;
        this.clock = clock;
    }

    @PostConstruct
    public void ensureIndexes() {
        rows.createIndex(ascending("dispatch", "status", "availableAt", "_id"));
    }

    @Override
    public void saveAll(AbstractDlqEventList list) {
        List<MongoDlq> batch = new ArrayList<>();
        Instant now = clock.now();
        try {
            for (AbstractDlqEvent event : list.getEventList()) {
                batch.add(MongoDlq.pending(event, list.getTxId(), mapper.writeValueAsString(event), now));
            }
            if (!batch.isEmpty()) {
                rows.insertMany(batch);
            }
        } catch (Exception e) {
            String message = "Mongo DLQ enqueue failed: " + list.getTxId();
            throw MongoTransientFailures.isTransient(e)
                    ? new TemporaryDlqPersistenceException(message, e)
                    : new DlqPersistenceException(message, e);
        }
    }

    @Override
    public void complete(String id) {
        rows.updateOne(and(eq("_id", id), eq("dispatch", MongoDlq.DISPATCH)),
                combine(set("status", COMPLETED.name()), unset("owner")));
    }

    @Override
    public void fail(String id, String errorMessage) {
        rows.updateOne(and(eq("_id", id), eq("dispatch", MongoDlq.DISPATCH), ne("status", COMPLETED.name())),
                combine(set("status", CONSUME_FAILED.name()), set("errorMessage", errorMessage), unset("owner")));
    }
}
