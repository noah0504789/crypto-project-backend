package org.example.outboxpoller.outbox;

import lombok.RequiredArgsConstructor;
import org.example.common.outbox.application.port.in.OutboxRelayUseCase;
import org.example.common.outbox.domain.OutboxDispatchType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
@RequiredArgsConstructor
public class OutboxEventScheduler {

    private final OutboxRelayUseCase outboxRelay;
    private final OutboxPollerProperties outboxPollerProperties;

    @Scheduled(fixedDelayString = "${poller.outbox.general.fixed-delay-ms}")
    public void pollGeneral() {
        OutboxPollerProperties.Item item = outboxPollerProperties.general();
        if (!item.enabled()) return;

        outboxRelay.publishPending(OutboxDispatchType.GENERAL, item.batchSize(), item.maxRetryCnt(),
                Duration.ofMillis(item.retryDelayMs()));
    }

    @Scheduled(fixedDelayString = "${poller.outbox.broadcast.fixed-delay-ms}")
    public void pollBroadcast() {
        OutboxPollerProperties.Item item = outboxPollerProperties.broadcast();
        if (!item.enabled()) return;

        outboxRelay.publishPending(OutboxDispatchType.BROADCAST, item.batchSize(), item.maxRetryCnt(),
                Duration.ofMillis(item.retryDelayMs()));
    }
}
