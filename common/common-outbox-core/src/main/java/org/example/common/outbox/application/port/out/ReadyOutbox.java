package org.example.common.outbox.application.port.out;

/** 지금 발행할 수 있는 Outbox 한 건. */
public record ReadyOutbox(OutboxMessage message, OutboxStream stream, int attempts) {
}
