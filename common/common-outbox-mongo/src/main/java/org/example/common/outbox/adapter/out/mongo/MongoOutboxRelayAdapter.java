package org.example.common.outbox.adapter.out.mongo;

import org.example.common.outbox.application.port.out.OutboxLease;
import org.example.common.outbox.application.port.out.OutboxRelayStorePort;
import org.example.common.outbox.application.port.out.OutboxStream;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.FindOneAndUpdateOptions;
import com.mongodb.client.model.ReturnDocument;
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
import java.util.UUID;

import static com.mongodb.client.model.Aggregates.*;
import static com.mongodb.client.model.Accumulators.first;
import static com.mongodb.client.model.Filters.*;
import static com.mongodb.client.model.Sorts.ascending;
import static com.mongodb.client.model.Updates.*;
import static org.example.common.outbox.domain.OutboxStatus.*;

@RequiredArgsConstructor
public class MongoOutboxRelayAdapter implements OutboxRelayStorePort {

    private final MongoCollection<Document> rows;


    @Override
    public List<OutboxStream> readyStreams(OutboxDispatchType type, int size, Instant now, Duration retryDelay) {
        // Select the head before filtering retries and leases (availableAt holds the retry time, so retryDelay is unused). A failed head must block its successors.
        return rows.aggregate(List.of(
                        match(and(eq("dispatch", type.name()), eq("active", true))),
                        sort(ascending("stream", "sequence")),
                        group("$stream", first("status", "$status"), first("due", "$availableAt"),
                                first("created", "$createdAt")),
                        match(and(eq("status", PENDING.name()), lte("due", Date.from(now)))),
                        sort(ascending("created", "_id")), limit(size)))
                .allowDiskUse(true)
                .map(row -> row.get("_id", Document.class))
                .map(stream -> new OutboxStream(stream.getString("destination"), stream.getString("key")))
                .into(new ArrayList<>());
    }

    @Override
    public OutboxLease claim(OutboxDispatchType type, OutboxStream stream, Instant now, Instant until, Duration retryDelay) {
        Document head = rows.find(and(eq("dispatch", type.name()), eq("active", true), eq("stream", streamDocument(stream))))
                .sort(ascending("sequence"))
                .projection(new Document("_id", 1))
                .first();
        if (head == null) return null;
        String owner = UUID.randomUUID().toString();
        MongoOutbox row = rows.withDocumentClass(MongoOutbox.class).findOneAndUpdate(and(eq("_id", head.getString("_id")), eq("status", PENDING.name()),
                        lte("availableAt", Date.from(now))),
                combine(set("owner", owner), set("availableAt", Date.from(until))),
                new FindOneAndUpdateOptions().returnDocument(ReturnDocument.AFTER));
        if (row == null) return null;
        return new OutboxLease(row.toMessage(), stream, row.owner(), row.attempts());
    }

    @Override
    public boolean markPublished(OutboxLease lease) {
        return rows.updateOne(owned(lease), combine(set("status", PUBLISHED.name()), set("active", false),
                unset("owner"), currentDate("publishedAt"))).getModifiedCount() == 1;
    }

    @Override
    public void recordFailure(OutboxLease lease, int maxAttempts, Instant retryAt) {
        String status = lease.attempts() + 1 >= maxAttempts ? FAILED.name() : PENDING.name();
        rows.updateOne(owned(lease), combine(set("status", status), inc("attempts", 1),
                set("availableAt", Date.from(retryAt)), unset("owner")));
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

    // 저장된 stream 하위 문서와 필드 순서까지 같아야 일치한다(MongoOutbox.Stream 순서).
    private static Document streamDocument(OutboxStream stream) {
        return new Document("destination", stream.destination()).append("key", stream.partitionKey());
    }

    private Bson owned(OutboxLease lease) {
        return and(eq("_id", lease.message().id()), eq("owner", lease.owner()), eq("status", PENDING.name()));
    }

}
