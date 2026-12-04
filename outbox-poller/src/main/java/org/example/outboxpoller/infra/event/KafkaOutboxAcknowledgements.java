package org.example.outboxpoller.infra.event;

import org.example.outboxpoller.infra.exception.OutboxPollerInfrastructureException;
import org.springframework.cloud.stream.config.ProducerMessageHandlerCustomizer;
import org.springframework.cloud.stream.function.StreamBridge;
import org.springframework.integration.channel.DirectChannel;
import org.springframework.integration.kafka.outbound.KafkaProducerMessageHandler;
import org.springframework.integration.kafka.support.KafkaIntegrationHeaders;
import org.springframework.messaging.Message;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicReference;

@Component
public class KafkaOutboxAcknowledgements implements ProducerMessageHandlerCustomizer<KafkaProducerMessageHandler<?, ?>> {

    private final ConcurrentMap<String, AtomicReference<CompletableFuture<?>>> handoffs = new ConcurrentHashMap<>();
    private final DirectChannel futures = new DirectChannel();

    public KafkaOutboxAcknowledgements() {
        futures.subscribe(message -> {
            byte[] token = message.getHeaders().get(KafkaIntegrationHeaders.FUTURE_TOKEN, byte[].class);
            AtomicReference<CompletableFuture<?>> handoff = handoffs.get(new String(token, StandardCharsets.UTF_8));
            if (handoff != null) {
                handoff.set((CompletableFuture<?>) message.getPayload());
            }
        });
    }

    @Override
    public void configure(KafkaProducerMessageHandler<?, ?> handler, String destinationName) {
        handler.setFuturesChannel(futures);
    }

    public CompletionStage<Void> send(StreamBridge streamBridge, String destination, Message<String> message) {
        String token = UUID.randomUUID().toString();
        // The handler removes this local token from the Kafka record and returns the future on the direct channel.
        Message<String> request = MessageBuilder.fromMessage(message)
                .setHeader(KafkaIntegrationHeaders.FUTURE_TOKEN, token.getBytes(StandardCharsets.UTF_8))
                .build();
        AtomicReference<CompletableFuture<?>> handoff = new AtomicReference<>();
        handoffs.put(token, handoff);
        try {
            if (!streamBridge.send(destination, request)) {
                throw new OutboxPollerInfrastructureException("outbox publish failed! destination=" + destination);
            }
            CompletableFuture<?> future = handoff.get();
            if (future == null) {
                throw new OutboxPollerInfrastructureException("Kafka send future missing! destination=" + destination);
            }
            return future.thenApply(ignored -> null);
        } finally {
            handoffs.remove(token);
        }
    }
}
