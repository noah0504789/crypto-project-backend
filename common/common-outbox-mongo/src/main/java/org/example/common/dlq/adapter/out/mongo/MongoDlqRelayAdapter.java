package org.example.common.dlq.adapter.out.mongo;

import org.example.common.dlq.application.port.out.DlqLease;
import org.example.common.dlq.application.port.out.DlqRelayStorePort;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.FindOneAndUpdateOptions;
import com.mongodb.client.model.ReturnDocument;
import org.bson.Document;

import java.time.Instant;
import java.util.UUID;

import static com.mongodb.client.model.Filters.and;
import static com.mongodb.client.model.Filters.eq;
import static com.mongodb.client.model.Filters.lte;
import static com.mongodb.client.model.Sorts.ascending;
import static com.mongodb.client.model.Updates.combine;
import static com.mongodb.client.model.Updates.set;
import static com.mongodb.client.model.Updates.unset;
import static org.example.common.dlq.domain.DlqStatus.PENDING;
import static org.example.common.dlq.domain.DlqStatus.PUBLISHED;
import static org.example.common.dlq.domain.DlqStatus.PUBLISH_FAILED;

/** 폴러 쪽 DLQ 릴레이. 저장소(DB)마다 하나씩 만들어 PENDING 문서를 선점하고 발행 결과를 남긴다. */
public class MongoDlqRelayAdapter implements DlqRelayStorePort {

    private final MongoCollection<MongoDlq> rows;

    public MongoDlqRelayAdapter(MongoCollection<Document> outbox) {
        rows = outbox.withDocumentClass(MongoDlq.class);
    }

    @Override
    public DlqLease claim(Instant now, Instant until) {
        MongoDlq row = rows.findOneAndUpdate(
                and(eq("dispatch", MongoDlq.DISPATCH), eq("status", PENDING.name()), lte("availableAt", now)),
                combine(set("owner", UUID.randomUUID().toString()), set("availableAt", until)),
                new FindOneAndUpdateOptions().sort(ascending("availableAt", "_id")).returnDocument(ReturnDocument.AFTER));
        return row == null ? null : new DlqLease(row.message(), row.owner());
    }

    // A fast consumer can finish before the producer records its broker acknowledgement.
    @Override
    public boolean finish(DlqLease lease, boolean sent) {
        return rows.updateOne(and(eq("_id", lease.message().id()), eq("dispatch", MongoDlq.DISPATCH), eq("owner", lease.owner()),
                        eq("status", PENDING.name())),
                combine(set("status", (sent ? PUBLISHED : PUBLISH_FAILED).name()), unset("owner"))).getMatchedCount() == 1;
    }
}
