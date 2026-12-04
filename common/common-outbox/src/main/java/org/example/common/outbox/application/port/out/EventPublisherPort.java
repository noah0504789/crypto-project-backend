package org.example.common.outbox.application.port.out;

import org.example.common.dlq.adapter.out.JpaDlq;
import org.example.common.outbox.adapter.out.JpaOutbox;

import java.util.concurrent.CompletionStage;

public interface EventPublisherPort {

    /** Completes successfully when the broker acknowledges the send. */
    CompletionStage<Void> publish(JpaOutbox outbox);

    void publish(JpaDlq dlq);
}
