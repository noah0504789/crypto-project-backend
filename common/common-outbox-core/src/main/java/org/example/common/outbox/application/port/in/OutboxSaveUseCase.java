package org.example.common.outbox.application.port.in;

import org.example.common.outbox.domain.event.AbstractOutboxEventList;

/** 발행할 이벤트 목록을 서비스의 Outbox 저장소에 기록한다. 저장소마다 구현한다(JPA·MongoDB). */
public interface OutboxSaveUseCase {

    void saveAll(AbstractOutboxEventList eventList);
}
