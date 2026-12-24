package org.example.common.dlq.adapter.out.mongo;

import org.example.common.dlq.application.port.out.DlqMessage;
import org.example.common.dlq.application.port.out.DlqRelayStorePort;
import com.mongodb.client.MongoCollection;
import org.bson.Document;

import java.time.Instant;

import static com.mongodb.client.model.Filters.and;
import static com.mongodb.client.model.Filters.eq;
import static com.mongodb.client.model.Filters.lte;
import static com.mongodb.client.model.Sorts.ascending;
import static com.mongodb.client.model.Updates.set;
import static org.example.common.dlq.domain.DlqStatus.PENDING;
import static org.example.common.dlq.domain.DlqStatus.PUBLISHED;
import static org.example.common.dlq.domain.DlqStatus.PUBLISH_FAILED;

/** 폴러 쪽 DLQ 릴레이. 저장소(DB)마다 하나씩 만들어 PENDING 문서를 가져오고 발행 결과를 남긴다. */
public class MongoDlqRelayAdapter implements DlqRelayStorePort {

    private final MongoCollection<MongoDlq> rows;

    public MongoDlqRelayAdapter(MongoCollection<Document> outbox) {
        rows = outbox.withDocumentClass(MongoDlq.class);
    }

    @Override
    public DlqMessage claim(Instant now) {
        MongoDlq row = rows.find(and(eq("dispatch", MongoDlq.DISPATCH), eq("status", PENDING.name()), lte("availableAt", now)))
                .sort(ascending("availableAt", "_id"))
                .first();
        return row == null ? null : row.message();
    }

    // A fast consumer can finish before the producer records its broker acknowledgement.
    @Override
    public boolean finish(DlqMessage message, boolean sent) {
        return rows.updateOne(and(eq("_id", message.id()), eq("dispatch", MongoDlq.DISPATCH),
                        eq("status", PENDING.name())),
                set("status", (sent ? PUBLISHED : PUBLISH_FAILED).name())).getMatchedCount() == 1;
    }
}
