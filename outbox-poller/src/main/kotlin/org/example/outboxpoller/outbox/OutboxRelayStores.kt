package org.example.outboxpoller.outbox

/** 릴레이가 차례로 돌 저장소 목록(MySQL 다음 설정의 MongoDB 순). */
data class OutboxRelayStores(val all: List<OutboxRelayStore>)
