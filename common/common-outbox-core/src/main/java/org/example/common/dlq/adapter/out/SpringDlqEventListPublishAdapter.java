package org.example.common.dlq.adapter.out;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.common.dlq.application.port.out.DlqEventListPublishPort;
import org.example.common.dlq.domain.event.AbstractDlqEventList;
import org.example.common.dlq.exception.DlqPersistenceException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class SpringDlqEventListPublishAdapter implements DlqEventListPublishPort {

    private final ApplicationEventPublisher publisher;

    @Override
    public void publish(AbstractDlqEventList eventList) {
        if (eventList == null) {
            log.warn("[dlq] event list publish skipped. eventList is null");
            return;
        }

        if (eventList.getEventList().isEmpty()) {
            log.debug("[dlq] event list publish skipped. eventList is empty");
            return;
        }

        try {
            publisher.publishEvent(eventList);
        } catch (DlqPersistenceException e) {
            throw e;
        } catch (RuntimeException e) {
            // 저장소 예외 번역은 각 저장소의 리스너가 한다. 여기까지 온 예외는 그대로 감싼다.
            throw new DlqPersistenceException("failed to publish dlq event list. txId=" + eventList.getTxId(), e);
        }
    }
}
