package org.example.outboxpoller.outbox.failed;

import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicBoolean;

@Component
public class FailedOutboxPollerState {

    private final AtomicBoolean enabled = new AtomicBoolean(false);

    public boolean isEnabled() {
        return enabled.get();
    }

    public void start() {
        enabled.set(true);
    }

    public void stop() {
        enabled.set(false);
    }
}
