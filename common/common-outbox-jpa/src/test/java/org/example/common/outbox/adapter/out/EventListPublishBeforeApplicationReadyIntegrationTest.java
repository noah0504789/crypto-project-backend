package org.example.common.outbox.adapter.out;

import org.example.common.dlq.adapter.out.SpringDlqEventListPublishAdapter;
import org.example.common.dlq.domain.event.AbstractDlqEvent;
import org.example.common.dlq.domain.event.AbstractDlqEventList;
import org.example.common.outbox.domain.event.AbstractOutboxEvent;
import org.example.common.outbox.domain.event.AbstractOutboxEventList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.event.EventListener;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * 웹 서버·Kafka 소비는 ApplicationReadyEvent 전에 시작하므로, 그 전에 들어온 발행도 리스너에 도달해야 한다.
 * SpringApplication 없이 띄운 컨텍스트에서는 ApplicationReadyEvent 가 발생하지 않는다.
 */
class EventListPublishBeforeApplicationReadyIntegrationTest {

    private AnnotationConfigApplicationContext context;

    @BeforeEach
    void setUp() {
        context = new AnnotationConfigApplicationContext(
                SpringOutboxEventListPublishAdapter.class,
                SpringDlqEventListPublishAdapter.class,
                CapturingListener.class
        );
    }

    @AfterEach
    void tearDown() {
        context.close();
    }

    @Test
    @DisplayName("ApplicationReadyEvent 전에도 Outbox 이벤트 목록 발행이 리스너에 도달한다")
    void outboxEventListReachesListenerBeforeApplicationReady() {
        // given
        AbstractOutboxEventList eventList = new AbstractOutboxEventList() {
        };
        eventList.addEvent(mock(AbstractOutboxEvent.class));

        // when
        context.getBean(SpringOutboxEventListPublishAdapter.class)
                .publish(eventList);

        // then
        CapturingListener listener = context.getBean(CapturingListener.class);
        assertThat(listener.readyEventReceived).isFalse();
        assertThat(listener.outboxEventLists).containsExactly(eventList);
    }

    @Test
    @DisplayName("ApplicationReadyEvent 전에도 DLQ 이벤트 목록 발행이 리스너에 도달한다")
    void dlqEventListReachesListenerBeforeApplicationReady() {
        // given
        AbstractDlqEventList eventList = new AbstractDlqEventList() {
        };
        eventList.addEvent(mock(AbstractDlqEvent.class));

        // when
        context.getBean(SpringDlqEventListPublishAdapter.class)
                .publish(eventList);

        // then
        CapturingListener listener = context.getBean(CapturingListener.class);
        assertThat(listener.readyEventReceived).isFalse();
        assertThat(listener.dlqEventLists).containsExactly(eventList);
    }

    static class CapturingListener {

        private final List<AbstractOutboxEventList> outboxEventLists = new ArrayList<>();
        private final List<AbstractDlqEventList> dlqEventLists = new ArrayList<>();
        private boolean readyEventReceived;

        @EventListener
        public void onOutbox(AbstractOutboxEventList eventList) {
            outboxEventLists.add(eventList);
        }

        @EventListener
        public void onDlq(AbstractDlqEventList eventList) {
            dlqEventLists.add(eventList);
        }

        @EventListener
        public void onReady(ApplicationReadyEvent event) {
            readyEventReceived = true;
        }
    }
}
