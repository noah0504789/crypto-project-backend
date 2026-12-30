package org.example.chat.chatmessage.application.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.example.chat.chatmessage.application.event.ChatMessageCacheRefillEvent;
import org.example.chat.chatmessage.application.event.dlq.ChatMessageCacheRefillDlqEvent;
import org.example.chat.chatmessage.application.event.dlq.ChatMessageDlqEventList;
import org.example.chat.chatmessage.application.port.out.ChatMessageCachePort;
import org.example.chat.chatmessage.application.port.out.ChatMessagePersistencePort;
import org.example.chat.chatmessage.application.service.result.ChatMessageStoredState;
import org.example.chat.chatroom.application.port.out.ChatRoomPersistencePort;
import org.example.chat.chatroom.domain.model.ChatRoom;
import org.example.chat.exception.ChatCacheException;
import org.example.chat.exception.TemporaryChatCacheException;
import org.example.chat.exception.TemporaryChatPersistenceException;
import org.example.common.dlq.application.port.out.DlqEventListPublishPort;
import org.example.contract.chatmessage.ChatMessagePayload;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;

@ExtendWith(MockitoExtension.class)
class ChatMessageCacheRefillServiceUnitTest {

    private static final String TX_ID = "tx-1";
    private static final ChatMessagePayload PAYLOAD = new ChatMessagePayload(
            "100000000000000000000001", "000000000000000000000001", "writer-1", "hello", Instant.parse("2026-01-01T01:00:00Z"));

    @Mock
    private ChatMessagePersistencePort messages;

    @Mock
    private ChatRoomPersistencePort rooms;

    @Mock
    private ChatMessageCachePort cache;

    @Mock
    private DlqEventListPublishPort dlq;

    private ChatMessageCacheRefillService sut;

    @BeforeEach
    void setUp() {
        sut = new ChatMessageCacheRefillService(messages, rooms, cache, dlq);
    }

    @ParameterizedTest
    @CsvSource({"NOT_STORED, false", "STORED, true"})
    @DisplayName("이벤트에 담긴 내용으로 캐시를 채우고 본문이 저장됐는지를 함께 넘긴다")
    void refillsFromPayload(ChatMessageStoredState state, boolean stored) {
        givenState(state);

        sut.handle(new ChatMessageCacheRefillEvent(PAYLOAD), TX_ID);

        then(cache).should().refill(argThat(message -> message.getId().equals(PAYLOAD.id())
                && message.getContent().equals(PAYLOAD.content())
                && message.createdAtInstant().equals(PAYLOAD.createdAt())), eq(stored));
        then(dlq).shouldHaveNoInteractions();
    }

    @Test
    @DisplayName("취소된 메시지는 채우지 않는다")
    void skipsCancelledMessage() {
        given(messages.findStoredState(PAYLOAD.id())).willReturn(ChatMessageStoredState.DELETED);

        sut.handle(new ChatMessageCacheRefillEvent(PAYLOAD), TX_ID);

        then(cache).shouldHaveNoInteractions();
    }

    @Test
    @DisplayName("닫힌 방의 메시지는 채우지 않는다")
    void skipsClosedRoom() {
        given(messages.findStoredState(PAYLOAD.id())).willReturn(ChatMessageStoredState.STORED);
        given(rooms.findById(PAYLOAD.roomId())).willReturn(Optional.empty());

        sut.handle(new ChatMessageCacheRefillEvent(PAYLOAD), TX_ID);

        then(cache).shouldHaveNoInteractions();
    }

    @Test
    @DisplayName("Redis 일시 장애는 DLQ 로 보내지 않고 예외를 올려 다시 시도하게 한다")
    void propagatesTemporaryCacheFailure() {
        givenState(ChatMessageStoredState.NOT_STORED);
        TemporaryChatCacheException failure = new TemporaryChatCacheException("redis down", new RuntimeException());
        willThrow(failure).given(cache).refill(any(), anyBoolean());

        assertThatThrownBy(() -> sut.handle(new ChatMessageCacheRefillEvent(PAYLOAD), TX_ID)).isSameAs(failure);

        then(dlq).shouldHaveNoInteractions();
    }

    @Test
    @DisplayName("MongoDB 일시 장애도 DLQ 로 보내지 않고 다시 시도하게 한다")
    void propagatesTemporaryPersistenceFailure() {
        TemporaryChatPersistenceException failure = new TemporaryChatPersistenceException("mongo down", new RuntimeException());
        given(messages.findStoredState(PAYLOAD.id())).willThrow(failure);

        assertThatThrownBy(() -> sut.handle(new ChatMessageCacheRefillEvent(PAYLOAD), TX_ID)).isSameAs(failure);

        then(dlq).shouldHaveNoInteractions();
    }

    @Test
    @DisplayName("다시 해도 안 되는 실패는 메시지 내용과 함께 DLQ 에 남긴다")
    void sendsPermanentFailureToDlq() {
        givenState(ChatMessageStoredState.NOT_STORED);
        willThrow(new ChatCacheException("bad data")).given(cache).refill(any(), anyBoolean());

        sut.handle(new ChatMessageCacheRefillEvent(PAYLOAD), TX_ID);

        ArgumentCaptor<ChatMessageDlqEventList> published = ArgumentCaptor.forClass(ChatMessageDlqEventList.class);
        then(dlq).should().publish(published.capture());
        assertThat(published.getValue().getEventList()).singleElement()
                .isInstanceOfSatisfying(ChatMessageCacheRefillDlqEvent.class, event -> {
                    assertThat(event.getPayload()).isEqualTo(PAYLOAD);
                    assertThat(event.getAggregateType()).isEqualTo("chatmessage-event.dlq");
                });
    }

    @Test
    @DisplayName("DLQ 재처리가 또 실패하면 예외를 올려 실패로 기록되게 한다")
    void dlqReprocessPropagatesFailure() {
        givenState(ChatMessageStoredState.NOT_STORED);
        ChatCacheException failure = new ChatCacheException("bad data");
        willThrow(failure).given(cache).refill(any(), anyBoolean());
        ChatMessageDlqService dlqService = new ChatMessageDlqService(mock(ChatMessageEventService.class), sut);

        assertThatThrownBy(() -> dlqService.handle(new ChatMessageCacheRefillDlqEvent(PAYLOAD, "bad data"))).isSameAs(failure);

        then(dlq).shouldHaveNoInteractions();
    }

    @Test
    @DisplayName("이벤트 JSON 은 payload 만 담고 그대로 다시 읽힌다")
    void eventJsonRoundTrip() throws Exception {
        ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());

        String json = mapper.writeValueAsString(new ChatMessageCacheRefillEvent(PAYLOAD));

        assertThat(mapper.readTree(json).fieldNames()).toIterable().containsExactly("payload");
        assertThat(mapper.readValue(json, ChatMessageCacheRefillEvent.class).getPayload()).isEqualTo(PAYLOAD);
    }

    private void givenState(ChatMessageStoredState state) {
        given(messages.findStoredState(PAYLOAD.id())).willReturn(state);
        given(rooms.findById(PAYLOAD.roomId())).willReturn(Optional.of(mock(ChatRoom.class)));
    }
}
