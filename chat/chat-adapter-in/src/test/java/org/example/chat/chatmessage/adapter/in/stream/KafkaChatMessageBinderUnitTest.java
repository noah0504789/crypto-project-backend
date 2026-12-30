package org.example.chat.chatmessage.adapter.in.stream;

import org.example.chat.chatmessage.application.port.in.ChatMessageCacheRefillHandler;
import org.example.chat.exception.TemporaryChatCacheException;
import org.example.chat.chatmessage.application.port.in.ChatMessageDlqHandler;
import org.example.chat.chatmessage.application.port.in.ChatMessageEventHandler;
import org.example.chat.chatmessage.application.port.out.ChatMessageMetricsPort;
import org.example.chat.chatmessage.application.event.ChatMessagePersistEvent;
import org.example.common.enums.KafkaHeaderKey;
import org.example.common.event.HandleableEvent;
import org.example.common.event.RecoverableEvent;
import org.example.common.dlq.application.port.in.DlqRecordUseCase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.*;
import org.springframework.messaging.Message;
import org.springframework.messaging.support.MessageBuilder;

import java.util.function.Consumer;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class KafkaChatMessageBinderUnitTest {

    @Mock
    private ChatMessageEventHandler chatMessageEventHandler;

    @Mock
    private ChatMessageCacheRefillHandler cacheRefillHandler;

    @Mock
    private ChatMessageDlqHandler chatMessageDlqHandler;

    @Mock
    private DlqRecordUseCase dlqRecord;

    @Mock
    private ChatMessageMetricsPort metrics;

    private KafkaChatMessageBinder sut;

    @BeforeEach
    void setUp() {
        sut = new KafkaChatMessageBinder();
    }

    private final String txId = "tx-1";
    private final String dlqId = "dlq-1";

    @Nested
    @DisplayName("chatMessageEventConsumer")
    class ChatMessageEventConsumerTest {

        @Test
        @DisplayName("batch payload를 ChatMessageEventHandler에 전달한다")
        void should_handle_chat_message_event() {
            // given
            @SuppressWarnings("unchecked")
            ChatMessagePersistEvent event = mock(ChatMessagePersistEvent.class);
            HandleableEvent<ChatMessageEventHandler> eventPayload = event;

            doAnswer(invocation -> {
                invocation.<Runnable>getArgument(0).run();
                return null;
            }).when(metrics).recordHandler(any(Runnable.class));

            Consumer<Message<List<HandleableEvent<ChatMessageEventHandler>>>> consumer =
                    sut.chatMessageEventConsumer(chatMessageEventHandler, metrics);

            Message<List<HandleableEvent<ChatMessageEventHandler>>> message = MessageBuilder
                    .withPayload(List.of(eventPayload))
                    .setHeader(KafkaHeaderKey.TRANSACTION_ID.value(), txId)
                    .build();

            // when
            consumer.accept(message);

            // then
            verify(metrics).recordHandler(any(Runnable.class));
            verify(chatMessageEventHandler).handleBatch(List.of(event), txId);
        }
    }

    @Test
    @DisplayName("캐시 채우기 실패는 소비자 밖으로 전파해 계속 다시 시도하게 한다")
    void should_propagate_cache_refill_failure() {
        // given
        @SuppressWarnings("unchecked")
        HandleableEvent<ChatMessageCacheRefillHandler> event = mock(HandleableEvent.class);
        TemporaryChatCacheException failure = new TemporaryChatCacheException("redis down", new RuntimeException());
        doThrow(failure).when(event).handle(cacheRefillHandler, txId);
        Message<HandleableEvent<ChatMessageCacheRefillHandler>> message = MessageBuilder
                .withPayload(event)
                .setHeader(KafkaHeaderKey.TRANSACTION_ID.value(), txId)
                .build();

        // when & then
        assertThatThrownBy(() -> sut.chatMessageCacheEventConsumer(cacheRefillHandler).accept(message)).isSameAs(failure);
    }

    @Nested
    @DisplayName("chatMessageDlqEventConsumer")
    class ChatMessageDlqEventConsumerTest {

        @Test
        @DisplayName("DLQ 이벤트 처리 성공 시 complete를 호출한다")
        void should_complete_when_dlq_event_handle_success() {
            // given
            @SuppressWarnings("unchecked")
            RecoverableEvent<ChatMessageDlqHandler> event = mock(RecoverableEvent.class);

            Consumer<Message<RecoverableEvent<ChatMessageDlqHandler>>> consumer =
                    sut.chatMessageDlqEventConsumer(chatMessageDlqHandler, dlqRecord);

            Message<RecoverableEvent<ChatMessageDlqHandler>> message = MessageBuilder
                    .withPayload(event)
                    .setHeader(KafkaHeaderKey.DLQ_ID.value(), dlqId)
                    .setHeader(KafkaHeaderKey.TRANSACTION_ID.value(), txId)
                    .build();

            // when
            consumer.accept(message);

            // then
            InOrder inOrder = inOrder(event, dlqRecord);

            inOrder.verify(event).handle(chatMessageDlqHandler);
            inOrder.verify(dlqRecord).complete(dlqId);

            verify(dlqRecord, never()).fail(anyString(), anyString());
        }

        @Test
        @DisplayName("DLQ 이벤트 처리 실패 시 fail을 호출하고 complete를 호출하지 않는다")
        void should_fail_when_dlq_event_handle_fails() {
            // given
            @SuppressWarnings("unchecked")
            RecoverableEvent<ChatMessageDlqHandler> event = mock(RecoverableEvent.class);

            RuntimeException exception = new RuntimeException("recover failed");

            doThrow(exception)
                    .when(event)
                    .handle(chatMessageDlqHandler);

            Consumer<Message<RecoverableEvent<ChatMessageDlqHandler>>> consumer =
                    sut.chatMessageDlqEventConsumer(chatMessageDlqHandler, dlqRecord);

            Message<RecoverableEvent<ChatMessageDlqHandler>> message = MessageBuilder
                    .withPayload(event)
                    .setHeader(KafkaHeaderKey.DLQ_ID.value(), dlqId)
                    .setHeader(KafkaHeaderKey.TRANSACTION_ID.value(), txId)
                    .build();

            // when
            consumer.accept(message);

            // then
            verify(event).handle(chatMessageDlqHandler);
            verify(dlqRecord).fail(dlqId, "recover failed");
            verify(dlqRecord, never()).complete(anyString());
        }
    }
}
