package org.example.common.dlq.adapter.in;

import lombok.RequiredArgsConstructor;
import org.example.common.dlq.application.port.in.DlqSaveUseCase;
import org.example.common.dlq.domain.event.AbstractDlqEventList;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** 발행 포트가 올린 이벤트 목록을 같은 스레드에서 저장한다. 호출자의 트랜잭션에 그대로 합류한다. */
@Component
@RequiredArgsConstructor
public class DlqEventListListener {

    private final DlqSaveUseCase saveUseCase;

    @EventListener
    public void handleDlqEventList(AbstractDlqEventList eventList) {
        saveUseCase.saveAll(eventList);
    }
}
