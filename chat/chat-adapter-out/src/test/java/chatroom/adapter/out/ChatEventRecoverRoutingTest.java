package chatroom.adapter.out;

import java.util.Set;
import org.example.chat.chatmessage.application.event.ChatMessagePersistEvent;
import org.example.chat.chatmessage.application.event.dlq.ChatMessageDlqEventList;
import org.example.chat.chatmessage.application.mapper.ChatMessagePayloadMapper;
import org.example.chat.chatmessage.application.port.out.ChatMessageMetricsPort;
import org.example.chat.chatmessage.application.port.out.ChatMessagePersistencePort;
import org.example.chat.chatmessage.application.port.in.ChatMessageEventHandler;
import org.example.chat.chatmessage.application.service.ChatMessageEventService;
import org.example.chat.chatmessage.domain.model.ChatMessage;
import org.example.chat.chatroom.application.event.ChatRoomInfoCacheInvalidateEvent;
import org.example.chat.chatroom.domain.model.ChatRoomCategory;
import org.example.chat.chatroom.application.event.dlq.ChatRoomDlqEventList;
import org.example.chat.chatroom.application.port.in.ChatRoomEventHandler;
import org.example.chat.chatroom.application.port.out.ChatRoomCachePort;
import org.example.chat.chatroom.application.port.out.ChatRoomPersistencePort;
import org.example.chat.chatroom.application.service.ChatRoomEventService;
import org.example.common.dlq.application.port.out.DlqEventListPublishPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.retry.annotation.EnableRetry;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.time.Instant;
import java.util.List;

import static org.mockito.BDDMockito.willThrow;
import static org.mockito.ArgumentMatchers.eq;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;

/** 실제 재시도 프록시로 재시도 대상이 아닌 실패도 @Recover 로 DLQ 에 기록되는지 확인한다. 직접 호출하는 단위 테스트로는 라우팅이 검증되지 않는다. */
@SpringJUnitConfig(ChatEventRecoverRoutingTest.Config.class)
@TestPropertySource(properties = {
        "chat.retry.max-attempts=2",
        "chat.retry.backoff-delay-ms=1",
        "chat.retry.backoff-multiplier=2"
})
class ChatEventRecoverRoutingTest {

    @Autowired
    private ChatMessageEventHandler messageEvents;

    @Autowired
    private ChatRoomEventHandler roomEvents;

    @Autowired
    private ChatMessagePersistencePort messages;

    @Autowired
    private ChatRoomPersistencePort rooms;

    @Autowired
    private DlqEventListPublishPort dlq;

    @Autowired
    private ChatRoomCachePort roomCache;

    @BeforeEach
    void setUp() {
        reset(messages, rooms, dlq, roomCache);
    }

    @Test
    @DisplayName("메시지 저장의 영구 실패는 재시도 없이 DLQ 에 기록되고 소비자로 전파되지 않는다")
    void permanentMessagePersistFailureGoesToDlq() {
        given(messages.saveAll(anySet())).willThrow(new IllegalStateException("permanent"));

        assertThatCode(() -> messageEvents.handleBatch(List.of(persistEvent()), "tx-1")).doesNotThrowAnyException();

        then(messages).should(times(1)).saveAll(anySet());
        then(dlq).should().publish(any(ChatMessageDlqEventList.class));
    }

    @Test
    @DisplayName("캐시 보정 이벤트의 재시도 대상이 아닌 실패도 재시도 없이 DLQ 에 기록된다")
    void nonTemporaryFailureOnCacheEventGoesToDlq() {
        willThrow(new IllegalStateException("unexpected redis reply"))
                .given(roomCache).invalidateRoom(eq("room-1"), any());

        assertThatCode(() -> roomEvents.handle(
                new ChatRoomInfoCacheInvalidateEvent("room-1", Set.of(ChatRoomCategory.FREE)), "tx-1")).doesNotThrowAnyException();

        then(roomCache).should(times(1)).invalidateRoom(eq("room-1"), any());
        then(dlq).should().publish(any(ChatRoomDlqEventList.class));
    }

    private static ChatMessagePersistEvent persistEvent() {
        ChatMessage message = ChatMessage.rehydrate(
                "100000000000000000000001",
                "000000000000000000000001",
                "writer-1",
                "hello",
                Instant.parse("2026-01-01T01:00:00Z")
        );
        return new ChatMessagePersistEvent(ChatMessagePayloadMapper.fromDomain(message));
    }

    @Configuration
    @EnableRetry
    static class Config {

        @Bean
        ChatMessagePersistencePort messages() {
            return mock(ChatMessagePersistencePort.class);
        }

        @Bean
        ChatRoomPersistencePort rooms() {
            return mock(ChatRoomPersistencePort.class);
        }

        @Bean
        DlqEventListPublishPort dlq() {
            return mock(DlqEventListPublishPort.class);
        }

        @Bean
        ChatMessageEventService chatMessageEventService(ChatMessagePersistencePort messages, ChatRoomPersistencePort rooms,
                                                        DlqEventListPublishPort dlq) {
            ChatMessageMetricsPort metrics = mock(ChatMessageMetricsPort.class, invocation -> {
                for (Object argument : invocation.getArguments()) {
                    if (argument instanceof Runnable action) {
                        action.run();
                    }
                }
                return null;
            });
            return new ChatMessageEventService(messages, rooms, dlq, metrics);
        }

        @Bean
        ChatRoomCachePort roomCache() {
            return mock(ChatRoomCachePort.class);
        }

        @Bean
        ChatRoomEventService chatRoomEventService(ChatRoomPersistencePort rooms, ChatRoomCachePort roomCache, DlqEventListPublishPort dlq) {
            return new ChatRoomEventService(rooms, roomCache, dlq);
        }
    }
}
