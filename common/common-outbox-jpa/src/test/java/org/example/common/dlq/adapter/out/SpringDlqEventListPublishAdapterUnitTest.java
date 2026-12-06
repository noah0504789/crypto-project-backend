package org.example.common.dlq.adapter.out;

import org.example.common.dlq.domain.event.AbstractDlqEvent;
import org.example.common.dlq.domain.event.AbstractDlqEventList;
import org.example.common.dlq.exception.DlqPersistenceException;
import org.example.common.dlq.exception.TemporaryDlqPersistenceException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.TransientDataAccessResourceException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class SpringDlqEventListPublishAdapterUnitTest {

    private ApplicationEventPublisher publisher;
    private SpringDlqEventListPublishAdapter sut;

    @BeforeEach
    void setUp() {
        publisher = mock(ApplicationEventPublisher.class);
        sut = new SpringDlqEventListPublishAdapter(publisher);
    }

    @Nested
    @DisplayName("publish")
    class PublishTest {

        @Test
        @DisplayName("eventList가 null이면 아무 작업도 하지 않는다")
        void publishSkippedWhenEventListIsNull() {
            // when
            sut.publish(null);

            // then
            verifyNoInteractions(publisher);
        }

        @Test
        @DisplayName("eventList가 비어 있으면 이벤트를 발행하지 않는다")
        void publishSkippedWhenEventListIsEmpty() {
            // given
            AbstractDlqEventList eventList = mock(AbstractDlqEventList.class);

            when(eventList.getEventList())
                    .thenReturn(List.of());

            // when
            sut.publish(eventList);

            // then
            verifyNoInteractions(publisher);
        }

        @Test
        @DisplayName("eventList가 있으면 ApplicationEventPublisher로 발행한다")
        void publishSuccess() {
            // given
            AbstractDlqEventList eventList = mock(AbstractDlqEventList.class);
            AbstractDlqEvent event = mock(AbstractDlqEvent.class);

            when(eventList.getEventList())
                    .thenReturn(List.of(event));

            // when
            sut.publish(eventList);

            // then
            verify(publisher).publishEvent(eventList);
        }

        @Test
        @DisplayName("발행 중 DlqPersistenceException이 발생하면 그대로 전파한다")
        void publishThrowsDlqPersistenceExceptionAsIs() {
            // given
            AbstractDlqEventList eventList = mock(AbstractDlqEventList.class);
            AbstractDlqEvent event = mock(AbstractDlqEvent.class);

            DlqPersistenceException exception = new DlqPersistenceException("dlq publish failed");

            when(eventList.getEventList())
                    .thenReturn(List.of(event));
            doThrow(exception)
                    .when(publisher)
                    .publishEvent(eventList);

            // when & then
            assertThatThrownBy(() -> sut.publish(eventList))
                    .isSameAs(exception);
        }

        @Test
        @DisplayName("발행 중 일시적 DataAccessException이 발생하면 TemporaryDlqPersistenceException으로 변환한다")
        void publishThrowsTemporaryDlqPersistenceExceptionWhenTemporaryFailureOccurs() {
            // given
            AbstractDlqEventList eventList = mock(AbstractDlqEventList.class);
            AbstractDlqEvent event = mock(AbstractDlqEvent.class);

            RuntimeException exception =
                    new TransientDataAccessResourceException("temporary dlq failure");

            when(eventList.getEventList())
                    .thenReturn(List.of(event));
            when(eventList.getTxId())
                    .thenReturn("tx-1");
            doThrow(exception)
                    .when(publisher)
                    .publishEvent(eventList);

            // when & then
            assertThatThrownBy(() -> sut.publish(eventList))
                    .isInstanceOf(TemporaryDlqPersistenceException.class)
                    .hasMessageContaining("failed to publish dlq event list")
                    .hasMessageContaining("txId=tx-1")
                    .hasCause(exception);
        }

        @Test
        @DisplayName("발행 중 일반 예외가 발생하면 DlqPersistenceException으로 변환한다")
        void publishThrowsDlqPersistenceExceptionWhenUnexpectedFailureOccurs() {
            // given
            AbstractDlqEventList eventList = mock(AbstractDlqEventList.class);
            AbstractDlqEvent event = mock(AbstractDlqEvent.class);

            RuntimeException exception = new RuntimeException("unexpected failure");

            when(eventList.getEventList())
                    .thenReturn(List.of(event));
            when(eventList.getTxId())
                    .thenReturn("tx-1");
            doThrow(exception)
                    .when(publisher)
                    .publishEvent(eventList);

            // when & then
            assertThatThrownBy(() -> sut.publish(eventList))
                    .isInstanceOf(DlqPersistenceException.class)
                    .isNotInstanceOf(TemporaryDlqPersistenceException.class)
                    .hasMessageContaining("failed to publish dlq event list")
                    .hasMessageContaining("txId=tx-1")
                    .hasCause(exception);
        }
    }
}
