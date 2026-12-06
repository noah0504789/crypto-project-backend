package org.example.common.outbox.application.port.out;

public record OutboxMessage(String id, String transactionId, String eventType, String partitionKey,
                            String destination, String payload) {
}
