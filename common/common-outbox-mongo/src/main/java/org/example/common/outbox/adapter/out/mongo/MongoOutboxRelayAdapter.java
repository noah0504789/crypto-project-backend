package org.example.common.outbox.adapter.out.mongo;

import org.example.common.outbox.application.port.out.ClaimedOutbox;
import org.example.common.outbox.application.port.out.OutboxRelayStorePort;
import org.example.common.outbox.application.port.out.OutboxStream;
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
        // Select the head before filtering retries (availableAt holds the retry time, so retryDelay is unused). A failed head must block its successors.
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
    public ClaimedOutbox claim(OutboxDispatchType type, OutboxStream stream, Instant now, Duration retryDelay) {
        Document head = rows.find(and(eq("dispatch", type.name()), eq("active", true), eq("stream", streamDocument(stream))))
                .sort(ascending("sequence"))
                .projection(new Document("_id", 1))
                .first();
        if (head == null) return null;
        MongoOutbox row = rows.withDocumentClass(MongoOutbox.class).find(and(eq("_id", head.getString("_id")), eq("status", PENDING.name()),
                        lte("availableAt", Date.from(now))))
                .first();
        if (row == null) return null;
        return new ClaimedOutbox(row.toMessage(), stream, row.attempts());
    }

    @Override
    public boolean markPublished(ClaimedOutbox claimed) {
        return rows.updateOne(pending(claimed), combine(set("status", PUBLISHED.name()), set("active", false),
                currentDate("publishedAt"))).getModifiedCount() == 1;
    }

    @Override
    public void recordFailure(ClaimedOutbox claimed, int maxAttempts, Instant retryAt) {
        String status = claimed.attempts() + 1 >= maxAttempts ? FAILED.name() : PENDING.name();
        rows.updateOne(pending(claimed), combine(set("status", status), inc("attempts", 1),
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

    // 저장된 stream 하위 문서와 필드 순서까지 같아야 일치한다(MongoOutbox.Stream 순서).
    private static Document streamDocument(OutboxStream stream) {
        return new Document("destination", stream.destination()).append("key", stream.partitionKey());
    }

    private Bson pending(ClaimedOutbox claimed) {
        return and(eq("_id", claimed.message().id()), eq("status", PENDING.name()));
    }

}
