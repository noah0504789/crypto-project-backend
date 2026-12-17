package org.example.common.outbox.application.port.out;

/** 릴레이가 발행하려고 잡은 Outbox 한 건. owner 는 선점을 지원하는 저장소만 채운다. */
public record OutboxLease(OutboxMessage message, OutboxStream stream, String owner, int attempts) {
}
