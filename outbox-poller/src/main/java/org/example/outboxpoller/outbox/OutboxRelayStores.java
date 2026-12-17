package org.example.outboxpoller.outbox;

import java.util.List;

/** 릴레이가 차례로 돌 저장소 목록(MySQL 다음 설정의 MongoDB 순). */
public record OutboxRelayStores(List<OutboxRelayStore> all) {

    public OutboxRelayStores {
        all = List.copyOf(all);
    }
}
