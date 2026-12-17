package org.example.common.dlq.adapter.out;

import static org.mockito.ArgumentMatchers.anyList;
import org.mockito.MockedStatic;
import org.example.common.dlq.exception.DlqPersistenceException;
import org.example.common.dlq.domain.event.AbstractDlqEventList;
import org.example.common.dlq.domain.event.AbstractDlqEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import org.example.common.time.Clock;



import org.example.common.exception.DlqNotFoundException;
import org.example.common.outbox.application.port.out.EventPublisherPort;
import org.example.common.dlq.domain.DlqStatus;
import org.example.common.outbox.domain.OutboxDomainType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class JpaDlqAdapterUnitTest {

    @Mock
    private EventPublisherPort eventPublisher;

    @Mock
    private JpaDlqRepository jpaDlqRepository;

    @Mock
    private Clock clock;

    @Mock
    private ObjectMapper objectMapper;

    private JpaDlqAdapter sut;


    @BeforeEach
    void setUp() {
        sut = new JpaDlqAdapter(jpaDlqRepository, objectMapper);
    }

    @Test
    @DisplayName("DLQ 이벤트 목록을 직렬화해 JpaDlq 로 바꾼 뒤 저장한다")
    void saveAll_serializesAndSaves() throws Exception {
        AbstractDlqEventList eventList = mock(AbstractDlqEventList.class);
        AbstractDlqEvent event = mock(AbstractDlqEvent.class);
        JpaDlq dlq = mock(JpaDlq.class);
        when(eventList.getTxId()).thenReturn("tx-1");
        when(eventList.getEventList()).thenReturn(List.of(event));
        when(objectMapper.writeValueAsString(event)).thenReturn("payload");

        try (MockedStatic<JpaDlq> jpaDlq = mockStatic(JpaDlq.class)) {
            jpaDlq.when(() -> JpaDlq.from(event, "tx-1", "payload")).thenReturn(dlq);

            sut.saveAll(eventList);
        }

        verify(jpaDlqRepository).saveAll(List.of(dlq));
    }

    @Test
    @DisplayName("직렬화에 실패하면 DlqPersistenceException 으로 감싸고 저장하지 않는다")
    void saveAll_serializationFailure() throws Exception {
        AbstractDlqEventList eventList = mock(AbstractDlqEventList.class);
        AbstractDlqEvent event = mock(AbstractDlqEvent.class);
        when(eventList.getTxId()).thenReturn("tx-1");
        when(eventList.getEventList()).thenReturn(List.of(event));
        when(objectMapper.writeValueAsString(event)).thenThrow(new JsonProcessingException("boom") {});

        assertThatThrownBy(() -> sut.saveAll(eventList)).isInstanceOf(DlqPersistenceException.class);
        verify(jpaDlqRepository, never()).saveAll(anyList());
    }

    @Test
    @DisplayName("DLQ 처리를 완료 상태로 변경한다")
    void complete_marksCompleted() {
        // given
        JpaDlq dlq = createDlq("dlq-1");

        when(jpaDlqRepository.findById("dlq-1"))
                .thenReturn(Optional.of(dlq));

        // when
        sut.complete("dlq-1");

        // then
        assertThat(dlq.getStatus())
                .isEqualTo(DlqStatus.COMPLETED);
    }

    @Test
    @DisplayName("DLQ 완료 대상이 없으면 예외를 던진다")
    void complete_whenDlqDoesNotExist_throwsException() {
        // given
        when(jpaDlqRepository.findById("missing-dlq"))
                .thenReturn(Optional.empty());

        // when & then
        assertThatThrownBy(() -> sut.complete("missing-dlq"))
                .isInstanceOf(DlqNotFoundException.class);
    }

    @Test
    @DisplayName("DLQ 처리를 실패 상태로 변경하고 에러 메시지를 남긴다")
    void fail_marksFailed() {
        // given
        JpaDlq dlq = createDlq("dlq-1");

        when(jpaDlqRepository.findById("dlq-1"))
                .thenReturn(Optional.of(dlq));

        // when
        sut.fail("dlq-1", "handler failed");

        // then
        assertThat(dlq.getStatus())
                .isEqualTo(DlqStatus.CONSUME_FAILED);
        assertThat(dlq.getErrorMessage())
                .isEqualTo("handler failed");
    }

    @Test
    @DisplayName("DLQ 실패 처리 대상이 없으면 예외를 던진다")
    void fail_whenDlqDoesNotExist_throwsException() {
        // given
        when(jpaDlqRepository.findById("missing-dlq"))
                .thenReturn(Optional.empty());

        // when & then
        assertThatThrownBy(() -> sut.fail("missing-dlq", "handler failed"))
                .isInstanceOf(DlqNotFoundException.class);
    }

    private JpaDlq createDlq(String id) {
        return JpaDlq.ofPending(
                id,
                "outbox-" + id,
                "ChatMessageCreatedEvent",
                "aggregate-" + id,
                "chat-message-topic",
                "tx-" + id,
                OutboxDomainType.CHAT,
                "publish failed",
                "{\"message\":\"hello\"}"
        );
    }
}
