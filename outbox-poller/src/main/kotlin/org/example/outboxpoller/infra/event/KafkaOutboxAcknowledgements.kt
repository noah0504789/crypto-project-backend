package org.example.outboxpoller.infra.event

import org.example.outboxpoller.infra.exception.OutboxPollerInfrastructureException
import org.springframework.cloud.stream.config.ProducerMessageHandlerCustomizer
import org.springframework.cloud.stream.function.StreamBridge
import org.springframework.integration.channel.DirectChannel
import org.springframework.integration.kafka.outbound.KafkaProducerMessageHandler
import org.springframework.integration.kafka.support.KafkaIntegrationHeaders
import org.springframework.messaging.Message
import org.springframework.messaging.support.MessageBuilder
import org.springframework.stereotype.Component
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentMap
import java.util.concurrent.atomic.AtomicReference

@Component
class KafkaOutboxAcknowledgements : ProducerMessageHandlerCustomizer<KafkaProducerMessageHandler<*, *>> {

    private val handoffs: ConcurrentMap<String, AtomicReference<CompletableFuture<*>?>> = ConcurrentHashMap()
    private val futures = DirectChannel()

    init {
        futures.subscribe { message ->
            val token = message.headers.get(KafkaIntegrationHeaders.FUTURE_TOKEN, ByteArray::class.java)
                ?: error("Kafka ACK missing ${KafkaIntegrationHeaders.FUTURE_TOKEN} header")
            handoffs[String(token)]?.set(
                message.payload as? CompletableFuture<*>
                    ?: error("Kafka ACK payload must be a CompletableFuture"),
            )
        }
    }

    override fun configure(handler: KafkaProducerMessageHandler<*, *>, destinationName: String) {
        handler.setFuturesChannel(futures)
    }

    fun send(streamBridge: StreamBridge, destination: String, message: Message<String>): CompletionStage<Void> {
        val token = UUID.randomUUID().toString()
        // The handler removes this local token from the Kafka record and returns the future on the direct channel.
        val request = MessageBuilder.fromMessage(message)
            .setHeader(KafkaIntegrationHeaders.FUTURE_TOKEN, token.toByteArray())
            .build()
        val handoff = AtomicReference<CompletableFuture<*>?>()
        handoffs[token] = handoff
        try {
            if (!streamBridge.send(destination, request)) {
                throw OutboxPollerInfrastructureException("outbox publish failed! destination=$destination")
            }
            val future = handoff.get()
                ?: throw OutboxPollerInfrastructureException("Kafka send future missing! destination=$destination")
            return future.thenApply { null }
        } finally {
            handoffs.remove(token)
        }
    }
}
