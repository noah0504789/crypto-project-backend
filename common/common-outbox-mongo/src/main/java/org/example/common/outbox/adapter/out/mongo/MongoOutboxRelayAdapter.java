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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.mongodb.client.model.Aggregates.*;
import static com.mongodb.client.model.Filters.*;
import static com.mongodb.client.model.Projections.include;
import static com.mongodb.client.model.Sorts.ascending;
import static com.mongodb.client.model.Updates.*;
import static com.mongodb.client.model.WindowOutputFields.documentNumber;
import static com.mongodb.client.model.WindowOutputFields.first;
import static com.mongodb.client.model.Windows.Bound.UNBOUNDED;
import static com.mongodb.client.model.Windows.documents;
import static org.example.common.outbox.domain.OutboxStatus.*;

@RequiredArgsConstructor
public class MongoOutboxRelayAdapter implements OutboxRelayStorePort {

    private static final Window WHOLE_STREAM = documents(UNBOUNDED, UNBOUNDED);

    private final MongoCollection<Document> rows;

    @Override
    public List<ReadyOutbox> findReady(OutboxDispatchType type, int limit, Instant now, Duration retryDelay) {
        Map<String, MongoOutbox> found = new LinkedHashMap<>();
        candidateIds(type, limit, now).forEach(id -> found.put(id, null));
        if (found.isEmpty()) return List.of();
        rows.withDocumentClass(MongoOutbox.class).find(in("_id", found.keySet())).forEach(row -> found.put(row.id(), row));

        Set<OutboxStream> blocked = new HashSet<>();
        List<ReadyOutbox> ready = new ArrayList<>();
        for (MongoOutbox row : found.values()) {
            OutboxStream stream = new OutboxStream(row.stream().destination(), row.stream().key());
            if (row.status() != PENDING || row.availableAt().isAfter(now)) {
                blocked.add(stream);
            }
            if (!blocked.contains(stream)) {
                ready.add(new ReadyOutbox(row.toMessage(), stream, row.attempts()));
            }
        }
        return ready;
    }

    // Rank rows within their stream so one busy key cannot take the whole batch. A blocked head excludes its stream before the limit applies.
    // availableAt holds the retry time, so retryDelay is unused. Payloads are read afterwards to keep the sort small.
    private List<String> candidateIds(OutboxDispatchType type, int limit, Instant now) {
        Document sequence = new Document("sequence", 1);
        return rows.aggregate(List.of(
                        match(and(eq("dispatch", type.name()), eq("active", true))),
                        project(include("stream", "sequence", "status", "availableAt", "createdAt")),
                        setWindowFields("$stream", sequence, documentNumber("position"),
                                first("headStatus", "$status", WHOLE_STREAM), first("headDue", "$availableAt", WHOLE_STREAM)),
                        match(and(eq("headStatus", PENDING.name()), lte("headDue", Date.from(now)))),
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
    public void recordFailure(ReadyOutbox outbox, int maxAttempts, Instant retryAt) {
        String status = outbox.attempts() + 1 >= maxAttempts ? FAILED.name() : PENDING.name();
        rows.updateOne(pending(outbox), combine(set("status", status), inc("attempts", 1),
                set("availableAt", Date.from(retryAt))));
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
