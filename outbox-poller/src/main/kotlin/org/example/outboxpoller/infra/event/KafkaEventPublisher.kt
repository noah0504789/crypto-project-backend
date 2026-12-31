package org.example.outboxpoller.infra.event

import org.example.common.dlq.application.port.out.DlqMessage
import org.example.common.event.KafkaEventFactory
import org.example.common.outbox.application.port.out.EventPublisherPort
import org.example.common.outbox.application.port.out.OutboxMessage
import org.springframework.cloud.stream.function.StreamBridge
import org.springframework.messaging.Message
import org.springframework.stereotype.Component
import java.util.concurrent.CompletionStage

@Component
class KafkaEventPublisher(
    private val streamBridge: StreamBridge,
    private val acknowledgements: KafkaOutboxAcknowledgements,
) : EventPublisherPort {

    override fun publish(outbox: OutboxMessage): CompletionStage<Void> {
        val message = KafkaEventFactory.createOutboxEventMessage(
            outbox.payload,
            outbox.partitionKey,
            outbox.eventType,
            outbox.id,
            outbox.transactionId,
        )

        return acknowledgements.send(streamBridge, outbox.destination, message)
    }

    override fun publish(dlq: DlqMessage): CompletionStage<Void> =
        acknowledgements.send(streamBridge, dlq.destination, dlqMessage(dlq))

    private fun dlqMessage(dlq: DlqMessage): Message<String> =
        KafkaEventFactory.createDlqEventMessage(
            dlq.payload,
            dlq.partitionKey,
            dlq.eventType,
            dlq.id,
            dlq.transactionId,
            dlq.id,
        )
}
