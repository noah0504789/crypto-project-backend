package org.example.common.dlq.application.port.out;

import java.time.Instant;
import java.util.List;

/** 릴레이가 쓰는 DLQ 저장소 접근(한 번에 조회 → 건마다 발행 결과 기록). */
public interface DlqRelayStorePort {

    /** 발행할 DLQ 를 오래된 순으로 최대 limit 건 돌려준다. */
    List<DlqMessage> findReady(int limit, Instant now);

    /** 발행 결과를 기록한다. 이미 PENDING 이 아니면 false. */
    boolean finish(DlqMessage message, boolean sent);
}
