package org.example.outboxpoller.outbox.failed;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class FailedOutboxPollerStateInitializer {

    private final FailedOutboxPollerState state;
    private final FailedOutboxPollerProperties properties;

    @PostConstruct
    public void init() {
        if (properties.enabled()) {
            state.start();
        } else {
            state.stop();
        }
    }
}
