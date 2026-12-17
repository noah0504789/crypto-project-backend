package org.example.outboxpoller.outbox.failed;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.common.outbox.application.port.in.OutboxRelayUseCase;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class FailedOutboxRequeueScheduler {

    private final OutboxRelayUseCase outboxRelay;
    private final FailedOutboxPollerState state;
    private final FailedOutboxPollerProperties properties;

    @Scheduled(fixedDelayString = "${poller.outbox-failed.fixed-delay-ms}")
    public void poll() {
        if (!state.isEnabled()) {
            return;
        }

        int count = outboxRelay.requeueFailed(properties.batchSize());
        if (count > 0) {
            log.info("[outbox-failed] requeued count={}", count);
        }
    }

}
