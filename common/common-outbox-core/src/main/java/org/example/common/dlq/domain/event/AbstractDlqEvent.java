package org.example.common.dlq.domain.event;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.example.common.util.EventIdUtils;
import org.example.common.outbox.domain.OutboxDomainType;

@Getter
@RequiredArgsConstructor
public abstract class AbstractDlqEvent {

    @JsonIgnore
    private final String sourceId;

    @JsonIgnore
    private final String aggregateId;

    @JsonIgnore
    private final String aggregateType;

    @JsonIgnore
    private final OutboxDomainType domainType;

    @JsonIgnore
    private final String errorMessage;

    /** Kafka __TypeId__ 헤더 값. 클래스 이름이 아니라 {@link org.example.common.enums.KafkaMessageType}의 논리 이름을 반환한다. */
    @JsonIgnore
    public abstract String getMessageType();

    public String generateId() {
        return EventIdUtils.generateUlid();
    }
}
