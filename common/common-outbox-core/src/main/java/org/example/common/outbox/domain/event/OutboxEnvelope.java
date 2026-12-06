package org.example.common.outbox.domain.event;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import org.example.common.outbox.domain.OutboxDispatchType;
import org.example.common.outbox.domain.OutboxDomainType;

@Getter
public final class OutboxEnvelope<T> extends AbstractOutboxEvent {
    private final T body;
    private final String messageType;
    private final OutboxDispatchType dispatchType;
    private final OutboxDomainType domainType;

    public OutboxEnvelope(T body, String messageType, String aggregateType, String aggregateId,
                          String partitionKey, OutboxDispatchType dispatchType, OutboxDomainType domainType) {
        super(aggregateType, aggregateId, partitionKey);
        this.body = body;
        this.messageType = messageType;
        this.dispatchType = dispatchType;
        this.domainType = domainType;
    }

    @JsonValue
    public T getBody() {
        return body;
    }
}
