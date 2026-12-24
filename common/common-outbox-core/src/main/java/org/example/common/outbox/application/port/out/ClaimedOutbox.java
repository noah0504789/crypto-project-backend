package org.example.common.outbox.application.port.out;

/** 릴레이가 발행하려고 잡은 Outbox 한 건. */
public record ClaimedOutbox(OutboxMessage message, OutboxStream stream, int attempts) {
}
