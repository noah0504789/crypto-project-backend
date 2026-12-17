package org.example.common.outbox.adapter.out;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.common.outbox.application.port.out.OutboxEventListPublishPort;
import org.example.common.outbox.domain.event.AbstractOutboxEventList;
import org.example.common.outbox.exception.OutboxPersistenceException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class SpringOutboxEventListPublishAdapter implements OutboxEventListPublishPort {

    private final ApplicationEventPublisher publisher;

    @Override
    public void publish(AbstractOutboxEventList eventList) {
        if (eventList == null) {
            log.warn("[outbox] event list publish skipped. eventList is null");
            return;
        }

        if (eventList.getEventList().isEmpty()) {
            log.debug("[outbox] event list publish skipped. eventList is empty");
            return;
        }

        try {
            publisher.publishEvent(eventList);
        } catch (OutboxPersistenceException e) {
            throw e;
        } catch (RuntimeException e) {
            // 저장소 예외 번역은 각 저장소의 리스너가 한다. 여기까지 온 예외는 그대로 감싼다.
            throw new OutboxPersistenceException("failed to publish outbox event list. txId=" + eventList.getTxId(), e);
        }
    }
}
