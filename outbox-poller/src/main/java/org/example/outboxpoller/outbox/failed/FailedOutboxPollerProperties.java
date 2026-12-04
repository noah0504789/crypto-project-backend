package org.example.outboxpoller.outbox.failed;

import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "poller.outbox-failed")
public record FailedOutboxPollerProperties(
        boolean enabled,
        @Positive int fixedDelayMs,
        @Positive int batchSize
) {
}
