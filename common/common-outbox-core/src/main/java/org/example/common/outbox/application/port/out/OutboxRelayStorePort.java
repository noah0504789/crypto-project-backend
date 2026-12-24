package org.example.common.outbox.application.port.out;

import org.example.common.outbox.domain.OutboxDispatchType;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * 릴레이가 쓰는 Outbox 저장소 접근. 폴러는 한 대만 돈다고 전제한다(ADR-002). 재시도 대기는 저장소마다 표현이 달라 두 값을 함께 받는다:
 * 마지막 실패 시각을 기준으로 판단하는 저장소는 retryDelay 를, 다음 시도 시각을 기록하는 저장소는 retryAt 을 쓴다.
 */
public interface OutboxRelayStorePort {

    /**
     * 지금 발행할 수 있는 건을 최대 limit 건 돌려준다. 같은 스트림의 건은 발행 순서대로 나온다.
     * 재시도 대기나 실패로 막힌 건이 있으면 그 스트림의 뒤 건은 빼고 돌려준다.
     */
    List<ReadyOutbox> findReady(OutboxDispatchType type, int limit, Instant now, Duration retryDelay);

    /** 브로커 ACK 뒤 완료로 기록한다. 이미 PENDING 이 아니면 false. */
    boolean markPublished(ReadyOutbox outbox);

    void recordFailure(ReadyOutbox outbox, int maxAttempts, Instant retryAt);

    int requeueFailed(int limit);
}
