package org.example.outboxpoller.outbox

import org.example.common.dlq.application.port.out.DlqRelayStorePort
import org.example.common.outbox.application.port.out.OutboxRelayStorePort

/** 릴레이가 돌 저장소 하나(이름은 로그·지표 태그). */
data class OutboxRelayStore(val name: String, val outbox: OutboxRelayStorePort, val deadLetters: DlqRelayStorePort)
