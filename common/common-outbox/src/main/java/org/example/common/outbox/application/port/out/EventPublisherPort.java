package org.example.common.outbox.application.port.out;

import org.example.common.dlq.adapter.out.JpaDlq;
import org.example.common.outbox.adapter.out.JpaOutbox;

import java.util.concurrent.CompletableFuture;

public interface EventPublisherPort {

    CompletableFuture<Void> publish(JpaOutbox outbox);

    void publish(JpaDlq dlq);
}
