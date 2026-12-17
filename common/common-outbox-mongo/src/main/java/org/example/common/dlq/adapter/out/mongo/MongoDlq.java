package org.example.common.dlq.adapter.out.mongo;

import java.time.Instant;
import org.bson.codecs.pojo.annotations.BsonId;
import org.example.common.dlq.application.port.out.DlqMessage;
import org.example.common.dlq.domain.DlqStatus;
import org.example.common.dlq.domain.event.AbstractDlqEvent;
import org.example.common.outbox.domain.OutboxDomainType;

public record MongoDlq(
        @BsonId String id,
        String transactionId,
        String eventType,
        String aggregateId,
        String aggregateType,
        OutboxDomainType domainType,
        String sourceId,
        String errorMessage,
        String payload,
        Instant createdAt,
        Instant availableAt,
        String dispatch,
        DlqStatus status,
        String owner
) {

    public static final String DISPATCH = "DLQ";

    public static MongoDlq pending(AbstractDlqEvent event, String transactionId, String payload, Instant now) {
        return new MongoDlq(
                event.generateId(),
                transactionId,
                event.getMessageType(),
                event.getAggregateId(),
                event.getAggregateType(),
                event.getDomainType(),
                event.getSourceId(),
                event.getErrorMessage(),
                payload,
                now,
                now,
                DISPATCH,
                DlqStatus.PENDING,
                null
        );
    }

    public DlqMessage message() {
        return new DlqMessage(id, transactionId, eventType, aggregateId, aggregateType, payload);
    }
}
