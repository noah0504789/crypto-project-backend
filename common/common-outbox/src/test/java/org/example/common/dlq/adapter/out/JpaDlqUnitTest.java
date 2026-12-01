package org.example.common.dlq.adapter.out;

import org.example.common.dlq.domain.event.AbstractDlqEvent;
import org.example.common.outbox.domain.OutboxDomainType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class JpaDlqUnitTest {

    @Test
    @DisplayName("from은 클래스 이름이 아니라 이벤트의 논리 이름을 eventType으로 저장한다")
    void from_storesLogicalMessageType() {
        // given
        AbstractDlqEvent event = new AbstractDlqEvent("source-1", "aggregate-1", "topic-1.dlq", OutboxDomainType.CHAT, "error") {
            @Override
            public String getMessageType() {
                return "test.dlq.v1";
            }
        };

        // when
        JpaDlq dlq = JpaDlq.from(event, "tx-1", "{}");

        // then
        assertThat(dlq.getEventType()).isEqualTo("test.dlq.v1");
    }
}
