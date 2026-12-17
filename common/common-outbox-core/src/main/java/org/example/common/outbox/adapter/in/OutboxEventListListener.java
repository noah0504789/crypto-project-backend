package org.example.common.outbox.adapter.in;

import lombok.RequiredArgsConstructor;
import org.example.common.outbox.application.port.in.OutboxSaveUseCase;
import org.example.common.outbox.domain.event.AbstractOutboxEventList;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** 발행 포트가 올린 이벤트 목록을 같은 스레드에서 저장한다. 호출자의 트랜잭션에 그대로 합류한다. */
@Component
@RequiredArgsConstructor
public class OutboxEventListListener {

    private final OutboxSaveUseCase saveUseCase;

    @EventListener
    public void handleOutboxEventList(AbstractOutboxEventList eventList) {
        saveUseCase.saveAll(eventList);
    }
}
