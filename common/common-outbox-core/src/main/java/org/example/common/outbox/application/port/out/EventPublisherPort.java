package org.example.common.outbox.application.port.out;

import org.example.common.dlq.application.port.out.DlqMessage;

import java.util.concurrent.CompletionStage;

public interface EventPublisherPort {

    /** Completes successfully when the broker acknowledges the send. */
    CompletionStage<Void> publish(OutboxMessage outbox);

    /** Completes successfully when the broker acknowledges the send. */
    CompletionStage<Void> publish(DlqMessage dlq);
}
