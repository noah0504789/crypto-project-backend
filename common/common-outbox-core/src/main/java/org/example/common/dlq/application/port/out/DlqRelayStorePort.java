package org.example.common.dlq.application.port.out;

import java.time.Instant;

/** 릴레이가 쓰는 DLQ 저장소 접근(한 건씩 선점 → 발행 결과 기록). */
public interface DlqRelayStorePort {

    /** 발행할 DLQ 한 건을 잡는다. 없으면 null. */
    DlqLease claim(Instant now, Instant leaseUntil);

    /** 발행 결과를 기록한다. 선점을 잃었으면 false. */
    boolean finish(DlqLease lease, boolean sent);
}
