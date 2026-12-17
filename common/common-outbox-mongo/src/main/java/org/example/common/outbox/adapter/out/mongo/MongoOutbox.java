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
        long sequence,
        OutboxDispatchType dispatch,
        String payload,
        Instant createdAt,
        Instant availableAt,
        int attempts,
        boolean active,
        OutboxStatus status,
        String owner,
        Instant publishedAt
) {

    public static final String COLLECTION = "outbox";

    public static MongoOutbox pending(AbstractOutboxEvent event, String transactionId, String payload,
                                      Stream stream, long sequence, Instant createdAt) {
        return new MongoOutbox(event.generateId(), transactionId, event.getMessageType(), event.getAggregateId(),
                stream, sequence, event.getDispatchType(), payload, createdAt, Instant.EPOCH,
                0, true, OutboxStatus.PENDING, null, null);
    }

    public OutboxMessage toMessage() {
        return new OutboxMessage(id, transactionId, eventType, stream.key(), stream.destination(), payload);
    }

    // Field order is part of the embedded sequence _id.
    public record Stream(String destination, String key) {
    }
}
