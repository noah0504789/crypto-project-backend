package org.example.common.outbox.application.port.out;

import org.example.common.outbox.domain.event.AbstractOutboxEventList;

/** 이벤트 목록을 서비스의 Outbox 저장소(JPA·MongoDB)에 기록한다. 저장소 예외는 Outbox 예외로 바꿔 던진다. */
public interface OutboxPersistencePort {

    void saveAll(AbstractOutboxEventList eventList);
}
