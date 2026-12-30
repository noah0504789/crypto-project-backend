package org.example.common.outbox.adapter.out.mongo;

import org.example.common.outbox.application.port.out.ReadyOutbox;
import org.example.common.outbox.application.port.out.OutboxRelayStorePort;
import org.example.common.outbox.application.port.out.OutboxStream;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Window;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.example.common.outbox.domain.OutboxDispatchType;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static com.mongodb.client.model.Aggregates.*;
import static com.mongodb.client.model.Filters.*;
import static com.mongodb.client.model.Projections.include;
import static com.mongodb.client.model.Sorts.ascending;
import static com.mongodb.client.model.Updates.*;
import static com.mongodb.client.model.WindowOutputFields.max;
import static com.mongodb.client.model.WindowOutputFields.sum;
import static com.mongodb.client.model.Windows.Bound.CURRENT;
import static com.mongodb.client.model.Windows.Bound.UNBOUNDED;
import static com.mongodb.client.model.Windows.documents;
import static org.example.common.outbox.domain.OutboxStatus.*;

@RequiredArgsConstructor
public class MongoOutboxRelayAdapter implements OutboxRelayStorePort {

    private static final Window UP_TO_THIS_ROW = documents(UNBOUNDED, CURRENT);

    private final MongoCollection<Document> rows;

    @Override
    public List<ReadyOutbox> findReady(OutboxDispatchType type, int limit, Instant now, Duration retryDelay) {
        List<String> ids = candidateIds(type, limit, now);
        if (ids.isEmpty()) return List.of();
        Map<String, MongoOutbox> found = new HashMap<>();
        rows.withDocumentClass(MongoOutbox.class).find(in("_id", ids)).forEach(row -> found.put(row.id(), row));
        return ids.stream()
                .map(found::get)
                .filter(Objects::nonNull)
                .map(row -> new ReadyOutbox(row.toMessage(), new OutboxStream(row.stream().destination(), row.stream().key()), row.attempts()))
                .toList();
    }

    // FAILED rows are skipped. A row waiting for its retry holds back itself and every later row of its stream.
    // Ranking rows within their stream keeps one busy key from taking the whole batch.
    // availableAt holds the retry time, so retryDelay is unused. Payloads are read afterwards to keep the sort small.
    private List<String> candidateIds(OutboxDispatchType type, int limit, Instant now) {
        return rows.aggregate(List.of(
                        match(and(eq("dispatch", type.name()), eq("status", PENDING.name()))),
                        project(include("stream", "createdAt", "availableAt")),
                        setWindowFields("$stream", ascending("createdAt", "_id"), sum("position", 1, UP_TO_THIS_ROW),
                                max("blockedUntil", "$availableAt", UP_TO_THIS_ROW)),
                        match(lte("blockedUntil", Date.from(now))),
                        sort(ascending("position", "createdAt", "_id")), limit(limit),
                        project(include("_id"))))
                .allowDiskUse(true)
                .map(row -> row.getString("_id"))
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
