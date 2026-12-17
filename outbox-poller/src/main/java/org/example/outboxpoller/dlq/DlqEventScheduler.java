package org.example.outboxpoller.dlq;

import lombok.RequiredArgsConstructor;
import org.example.common.outbox.application.port.in.OutboxRelayUseCase;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class DlqEventScheduler {

    private final OutboxRelayUseCase outboxRelay;
    private final DlqPollerState dlqPollerState;
    private final DlqPollerProperties dlqPollerProperties;

    @Scheduled(fixedDelayString = "${poller.dlq.fixed-delay-ms}")
    public void poll() {
        if (!dlqPollerState.isEnabled()) return;

        outboxRelay.publishDlq(dlqPollerProperties.batchSize());
    }
}
