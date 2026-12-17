package org.example.common.dlq.application.port.out;

import org.example.common.dlq.domain.event.AbstractDlqEventList;

/** DLQ 기록과 재처리 결과를 서비스의 DLQ 저장소(JPA·MongoDB)에 남긴다. 저장소 예외는 DLQ 예외로 바꿔 던진다. */
public interface DlqPersistencePort {

    void saveAll(AbstractDlqEventList eventList);

    void complete(String id);

    void fail(String id, String errorMessage);
}
