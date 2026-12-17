package org.example.common.outbox.application.port.in;

import org.example.common.outbox.domain.OutboxDispatchType;

import java.time.Duration;

/** 저장소의 미발행 Outbox·DLQ 를 Kafka 로 보내는 릴레이(폴러가 부른다). 저장소마다 구현한다(JPA·MongoDB). */
public interface OutboxRelayUseCase {

    void publishPending(OutboxDispatchType dispatchType, int batchSize, int maxRetryCnt, Duration retryDelay);

    int requeueFailed(int batchSize);

    void publishDlq(int batchSize);
}
