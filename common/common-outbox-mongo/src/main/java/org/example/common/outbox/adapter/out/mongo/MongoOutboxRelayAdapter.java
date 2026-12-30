package org.example.common.outbox.adapter.out.mongo;

import org.example.common.outbox.application.port.out.ReadyOutbox;
import org.example.common.outbox.application.port.out.OutboxRelayStorePort;
import com.mongodb.client.MongoCollection;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.example.common.outbox.domain.OutboxDispatchType;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;

import static com.mongodb.client.model.Filters.*;
import static com.mongodb.client.model.Sorts.ascending;
import static com.mongodb.client.model.Updates.*;
import static org.example.common.outbox.domain.OutboxStatus.*;

@RequiredArgsConstructor
public class MongoOutboxRelayAdapter implements OutboxRelayStorePort {

    private final MongoCollection<Document> rows;

    // availableAt holds the retry time, so retryDelay is unused.
    @Override
    public List<ReadyOutbox> findReady(OutboxDispatchType type, int limit, Instant now, Duration retryDelay) {
        return rows.withDocumentClass(MongoOutbox.class)
                .find(and(eq("dispatch", type.name()), eq("status", PENDING.name()), lte("availableAt", Date.from(now))))
                .sort(ascending("createdAt", "_id"))
                .limit(limit)
                .map(row -> new ReadyOutbox(row.toMessage(), row.attempts()))
                .into(new ArrayList<>());
    }

    @Override
    public boolean markPublished(ReadyOutbox outbox) {
        return rows.updateOne(pending(outbox), combine(set("status", PUBLISHED.name()), set("active", false),
                currentDate("publishedAt"))).getModifiedCount() == 1;
    }

    @Override
    public boolean recordFailure(ReadyOutbox outbox, int maxAttempts, Instant retryAt) {
        boolean exhausted = outbox.attempts() + 1 >= maxAttempts;
        long recorded = rows.updateOne(pending(outbox), combine(set("status", (exhausted ? FAILED : PENDING).name()),
                inc("attempts", 1), set("availableAt", Date.from(retryAt)))).getModifiedCount();
        return exhausted && recorded == 1;
    }

    @Override
    public int requeueFailed(int limit) {
        // DLQ documents share this collection. Only relay rows may be requeued.
        List<String> ids = rows.find(and(in("dispatch", dispatchNames()), eq("status", FAILED.name())))
                .sort(ascending("availableAt", "_id"))
                .projection(new Document("_id", 1))
                .limit(limit)
                .map(row -> row.getString("_id"))
                .into(new ArrayList<>());
        if (!ids.isEmpty()) {
            rows.updateMany(and(in("_id", ids), eq("status", FAILED.name())),
                    combine(set("status", PENDING.name()), set("attempts", 0), set("availableAt", new Date(0))));
        }
        return ids.size();
    }

    private static List<String> dispatchNames() {
        return Arrays.stream(OutboxDispatchType.values()).map(Enum::name).toList();
    }

    private Bson pending(ReadyOutbox outbox) {
        return and(eq("_id", outbox.message().id()), eq("status", PENDING.name()));
    }

}
