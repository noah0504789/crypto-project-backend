package org.example.common.dlq.application.port.in;

import org.example.common.dlq.domain.event.AbstractDlqEventList;

/** 재시도가 소진된 이벤트 목록을 서비스의 DLQ 저장소에 기록한다. 저장소마다 구현한다(JPA·MongoDB). */
public interface DlqSaveUseCase {

    void saveAll(AbstractDlqEventList eventList);
}
