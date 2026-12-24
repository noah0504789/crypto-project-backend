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

    /** 선두 건이 발행 가능한 스트림을 오래된 순으로 돌려준다. 선두가 막힌 스트림은 뒤 건도 기다린다. */
    List<OutboxStream> readyStreams(OutboxDispatchType type, int limit, Instant now, Duration retryDelay);

    /** 스트림의 선두 건을 가져온다. 잡았다는 표시를 남기지 않아 결과를 기록하기 전에는 같은 건이 다시 나온다. 발행할 수 없으면 null. */
    ClaimedOutbox claim(OutboxDispatchType type, OutboxStream stream, Instant now, Duration retryDelay);

    /** 브로커 ACK 뒤 완료로 기록한다. 이미 PENDING 이 아니면 false. */
    boolean markPublished(ClaimedOutbox claimed);

    void recordFailure(ClaimedOutbox claimed, int maxAttempts, Instant retryAt);

    int requeueFailed(int limit);
}
