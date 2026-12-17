package org.example.common.dlq.application.port.out;

public record DlqMessage(String id, String transactionId, String eventType, String partitionKey,
                            String destination, String payload) {
}
