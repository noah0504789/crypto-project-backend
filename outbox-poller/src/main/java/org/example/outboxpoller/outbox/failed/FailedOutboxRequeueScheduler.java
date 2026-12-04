package org.example.outboxpoller.outbox.failed;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.common.outbox.application.service.OutboxService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class FailedOutboxRequeueScheduler {

    private final OutboxService outboxService;
    private final FailedOutboxPollerState state;
    private final FailedOutboxPollerProperties properties;

    @Scheduled(fixedDelayString = "${poller.outbox-failed.fixed-delay-ms}")
    public void poll() {
        if (!state.isEnabled()) {
            return;
        }

        int count = outboxService.requeueFailed(properties.batchSize());
        if (count > 0) {
            log.info("[outbox-failed] requeued count={}", count);
        }
    }
}
