package org.example.common.outbox.adapter.out.mongo;

import org.bson.codecs.pojo.annotations.BsonId;
import org.example.common.outbox.application.port.out.OutboxMessage;
import org.example.common.outbox.domain.OutboxDispatchType;
import org.example.common.outbox.domain.OutboxStatus;
import org.example.common.outbox.domain.event.AbstractOutboxEvent;

import java.time.Instant;

// Driver record codecs preserve the relay's BSON names independently of the producer's Spring naming strategy.
public record MongoOutbox(
        @BsonId String id,
        String transactionId,
        String eventType,
        String aggregateId,
        Stream stream,
        OutboxDispatchType dispatch,
        String payload,
        Instant createdAt,
        Instant availableAt,
        int attempts,
        // Unused by this version. The previous relay reads it, so keep it until a rollback is no longer possible.
        boolean active,
        OutboxStatus status,
        Instant publishedAt
) {

    public static final String COLLECTION = "outbox";

    public static MongoOutbox pending(AbstractOutboxEvent event, String transactionId, String payload,
                                      Stream stream, Instant createdAt) {
        return new MongoOutbox(event.generateId(), transactionId, event.getMessageType(), event.getAggregateId(),
                stream, event.getDispatchType(), payload, createdAt, Instant.EPOCH,
                0, true, OutboxStatus.PENDING, null);
    }

    public OutboxMessage toMessage() {
        return new OutboxMessage(id, transactionId, eventType, stream.key(), stream.destination(), payload);
    }

    // Embedded documents compare field by field in order, so existing rows group with new ones only if this order stays.
    public record Stream(String destination, String key) {
    }
}
