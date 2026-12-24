package org.example.common.dlq.application.port.out;

import java.time.Instant;

/** 릴레이가 쓰는 DLQ 저장소 접근(한 건씩 가져오기 → 발행 결과 기록). */
public interface DlqRelayStorePort {

    /** 발행할 DLQ 한 건을 가져온다. 결과를 기록하기 전에는 같은 건이 다시 나온다. 없으면 null. */
    DlqMessage claim(Instant now);

    /** 발행 결과를 기록한다. 이미 PENDING 이 아니면 false. */
    boolean finish(DlqMessage message, boolean sent);
}
