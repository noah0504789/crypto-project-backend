package org.example.common.outbox.adapter.out;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.mockStatic;
import org.mockito.MockedStatic;
import org.example.common.outbox.exception.OutboxPersistenceException;
import org.example.common.outbox.domain.event.OutboxEnvelope;
import org.example.common.outbox.domain.event.AbstractOutboxEventList;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.JsonProcessingException;

import org.example.common.outbox.application.port.out.EventPublisherPort;
import org.example.common.outbox.domain.OutboxDispatchType;
import org.example.common.outbox.domain.OutboxDomainType;
import org.example.common.time.Clock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;

import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class JpaOutboxAdapterUnitTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    @Mock
    private JpaOutboxRepository jpaOutboxRepository;

    @Mock
    private EventPublisherPort outboxPublisher;

    @Mock
    private Clock clock;

    @Mock
    private ObjectMapper objectMapper;

    private JpaOutboxAdapter sut;


    @BeforeEach
    void setUp() {
        sut = new JpaOutboxAdapter(jpaOutboxRepository, objectMapper);
    }

    @Test
    @DisplayName("이벤트 목록을 직렬화해 JpaOutbox 로 바꾼 뒤 저장한다")
    void saveAll_serializesAndSaves() throws Exception {
        AbstractOutboxEventList eventList = mock(AbstractOutboxEventList.class);
        OutboxEnvelope<?> event = mock(OutboxEnvelope.class);
        JpaOutbox outbox = mock(JpaOutbox.class);
        when(eventList.getTxId()).thenReturn("tx-1");
        when(eventList.getEventList()).thenReturn(List.of(event));
        when(objectMapper.writeValueAsString(event)).thenReturn("payload");

        try (MockedStatic<JpaOutbox> jpaOutbox = mockStatic(JpaOutbox.class)) {
            jpaOutbox.when(() -> JpaOutbox.from(event, "tx-1", "payload")).thenReturn(outbox);

            sut.saveAll(eventList);
        }

        verify(jpaOutboxRepository).saveAll(List.of(outbox));
    }

    @Test
    @DisplayName("직렬화에 실패하면 OutboxPersistenceException 으로 감싸고 저장하지 않는다")
    void saveAll_serializationFailure() throws Exception {
        AbstractOutboxEventList eventList = mock(AbstractOutboxEventList.class);
        OutboxEnvelope<?> event = mock(OutboxEnvelope.class);
        when(eventList.getTxId()).thenReturn("tx-1");
        when(eventList.getEventList()).thenReturn(List.of(event));
        when(objectMapper.writeValueAsString(event)).thenThrow(new JsonProcessingException("boom") {});

        assertThatThrownBy(() -> sut.saveAll(eventList)).isInstanceOf(OutboxPersistenceException.class);
        verify(jpaOutboxRepository, never()).saveAll(anyList());
    }

    private JpaOutbox createOutbox(String id, OutboxDispatchType dispatchType, String partitionKey) {
        return JpaOutbox.ofPending(
                id,
                "tx-" + id,
                "aggregate-" + id,
                "chat-message-topic",
                partitionKey,
                "{\"message\":\"hello\"}",
                "ChatMessageCreatedEvent",
                OutboxDomainType.CHAT,
                dispatchType
        );
    }
}
