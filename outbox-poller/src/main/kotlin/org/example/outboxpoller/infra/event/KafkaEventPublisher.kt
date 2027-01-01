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

    override fun publish(outbox: OutboxMessage): CompletionStage<Void> =
        acknowledgements.send(streamBridge, outbox.destination, outbox.toKafkaMessage())

    override fun publish(dlq: DlqMessage): CompletionStage<Void> =
        acknowledgements.send(streamBridge, dlq.destination, dlq.toKafkaMessage())

    private fun OutboxMessage.toKafkaMessage(): Message<String> =
        KafkaEventFactory.createOutboxEventMessage(payload, partitionKey, eventType, id, transactionId)

    private fun DlqMessage.toKafkaMessage(): Message<String> =
        KafkaEventFactory.createDlqEventMessage(payload, partitionKey, eventType, id, transactionId, id)
}
