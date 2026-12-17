package org.example.outboxpoller.infra.event;

import lombok.RequiredArgsConstructor;
import org.example.common.outbox.application.port.out.EventPublisherPort;
import org.example.common.dlq.application.port.out.DlqMessage;
import org.example.common.event.KafkaEventFactory;
import org.example.common.outbox.application.port.out.OutboxMessage;
import org.springframework.cloud.stream.function.StreamBridge;
import org.springframework.messaging.Message;
import org.springframework.stereotype.Component;

import java.util.concurrent.CompletionStage;

@Component
@RequiredArgsConstructor
public class KafkaEventPublisher implements EventPublisherPort {

    private final StreamBridge streamBridge;
    private final KafkaOutboxAcknowledgements acknowledgements;

    @Override
    public CompletionStage<Void> publish(OutboxMessage outbox) {
        Message<String> message = KafkaEventFactory.createOutboxEventMessage(
                outbox.payload(),
                outbox.partitionKey(),
                outbox.eventType(),
                outbox.id(),
                outbox.transactionId()
        );

        return acknowledgements.send(streamBridge, outbox.destination(), message);
    }

    @Override
    public CompletionStage<Void> publish(DlqMessage dlq) {
        return acknowledgements.send(streamBridge, dlq.destination(), dlqMessage(dlq));
    }

    private Message<String> dlqMessage(DlqMessage dlq) {
        return KafkaEventFactory.createDlqEventMessage(
                dlq.payload(),
                dlq.partitionKey(),
                dlq.eventType(),
                dlq.id(),
                dlq.transactionId(),
                dlq.id()
        );
    }
}
