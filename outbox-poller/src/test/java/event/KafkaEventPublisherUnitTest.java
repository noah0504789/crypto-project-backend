package event;

import org.example.common.dlq.adapter.out.JpaDlq;
import org.example.outboxpoller.infra.event.KafkaEventPublisher;
import org.example.outboxpoller.infra.event.KafkaOutboxAcknowledgements;
import org.example.outboxpoller.infra.exception.OutboxPollerInfrastructureException;
import org.example.common.outbox.adapter.out.JpaOutbox;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cloud.stream.function.StreamBridge;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.Message;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class KafkaEventPublisherUnitTest {

    @Mock
    private StreamBridge streamBridge;

    @Mock
    private KafkaOutboxAcknowledgements acknowledgements;

    @InjectMocks
    private KafkaEventPublisher sut;

    @Test
    @DisplayName("JpaOutbox를 publish하면 destination으로 payload와 headers를 담은 메시지를 전송한다")
    void publishOutbox_sendsMessage() {
        // given
        JpaOutbox outbox = mock(JpaOutbox.class);

        when(outbox.getDestination()).thenReturn("chat-outbox-out-0");
        when(outbox.getPayload()).thenReturn("{\"message\":\"hello\"}");
        when(outbox.getPartitionKey()).thenReturn("room-1");
        when(outbox.getTransactionId()).thenReturn("tx-1");
        when(outbox.getEventType()).thenReturn("ChatMessageCreatedEvent");

        CompletableFuture<Void> ack = new CompletableFuture<>();
        when(acknowledgements.send(eq(streamBridge), eq("chat-outbox-out-0"), any(Message.class)))
                .thenReturn(ack);

        ArgumentCaptor<Message<String>> messageCaptor =
                ArgumentCaptor.forClass(Message.class);

        // when
        CompletionStage<Void> published = sut.publish(outbox);

        // then
        assertThat(published).isSameAs(ack);
        verify(acknowledgements).send(eq(streamBridge), eq("chat-outbox-out-0"), messageCaptor.capture());

        Message<String> message = messageCaptor.getValue();

        assertThat(message.getPayload()).isEqualTo("{\"message\":\"hello\"}");
        assertThat(message.getHeaders().get(KafkaHeaders.KEY)).isEqualTo("room-1");
        assertThat(message.getHeaders().get("transaction_id")).isEqualTo("tx-1");
        assertThat(message.getHeaders().get("__TypeId__")).isEqualTo("ChatMessageCreatedEvent");
    }

    @Test
    @DisplayName("StreamBridge가 Outbox 메시지를 수락하지 않으면 발행 실패가 된다")
    void publishOutbox_throwsExceptionWhenSendFails() {
        KafkaEventPublisher publisher = new KafkaEventPublisher(streamBridge, new KafkaOutboxAcknowledgements());
        JpaOutbox outbox = mock(JpaOutbox.class);
        when(outbox.getDestination()).thenReturn("chat-outbox-out-0");
        when(outbox.getPayload()).thenReturn("{}");
        when(streamBridge.send(eq("chat-outbox-out-0"), any(Message.class))).thenReturn(false);

        assertThatThrownBy(() -> publisher.publish(outbox))
                .isInstanceOf(OutboxPollerInfrastructureException.class)
                .hasMessageContaining("outbox publish failed")
                .hasMessageContaining("destination=chat-outbox-out-0");
    }

    @Test
    @DisplayName("JpaDlq를 publish하면 destination으로 payload와 headers를 담은 메시지를 전송한다")
    void publishDlq_sendsMessage() {
        // given
        JpaDlq dlq = mock(JpaDlq.class);

        when(dlq.getDestination()).thenReturn("chat-dlq-out-0");
        when(dlq.getPayload()).thenReturn("{\"failed\":\"event\"}");
        when(dlq.getAggregateId()).thenReturn("aggregate-1");
        when(dlq.getId()).thenReturn(String.valueOf(100));
        when(dlq.getTransactionId()).thenReturn("tx-2");
        when(dlq.getEventType()).thenReturn("ChatMessageFailedEvent");

        when(streamBridge.send(eq("chat-dlq-out-0"), any(Message.class)))
                .thenReturn(true);

        ArgumentCaptor<Message<String>> messageCaptor =
                ArgumentCaptor.forClass(Message.class);

        // when
        sut.publish(dlq);

        // then
        verify(streamBridge).send(eq("chat-dlq-out-0"), messageCaptor.capture());

        Message<String> message = messageCaptor.getValue();

        assertThat(message.getPayload()).isEqualTo("{\"failed\":\"event\"}");
        assertThat(message.getHeaders().get(KafkaHeaders.KEY)).isEqualTo("aggregate-1");
        assertThat(message.getHeaders().get("dlq_id")).isEqualTo(100+"");
        assertThat(message.getHeaders().get("transaction_id")).isEqualTo("tx-2");
        assertThat(message.getHeaders().get("__TypeId__")).isEqualTo("ChatMessageFailedEvent");
    }

    @Test
    @DisplayName("JpaDlq publish 실패 시 예외가 발생한다")
    void publishDlq_throwsExceptionWhenSendFails() {
        // given
        JpaDlq dlq = mock(JpaDlq.class);

        when(dlq.getDestination()).thenReturn("chat-dlq-out-0");
        when(dlq.getPayload()).thenReturn("{}");
        when(dlq.getAggregateId()).thenReturn("aggregate-1");
        when(dlq.getId()).thenReturn(String.valueOf(100));
        when(dlq.getTransactionId()).thenReturn("tx-2");
        when(dlq.getEventType()).thenReturn("ChatMessageFailedEvent");

        when(streamBridge.send(eq("chat-dlq-out-0"), any(Message.class)))
                .thenReturn(false);

        // when & then
        assertThatThrownBy(() -> sut.publish(dlq))
                .isInstanceOf(OutboxPollerInfrastructureException.class)
                .hasMessageContaining("dlq publish failed")
                .hasMessageContaining("destination=chat-dlq-out-0");

        verify(streamBridge).send(eq("chat-dlq-out-0"), any(Message.class));
    }
}
