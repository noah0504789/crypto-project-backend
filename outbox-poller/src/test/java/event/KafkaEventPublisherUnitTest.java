package event;

import org.example.common.dlq.application.port.out.DlqMessage;
import org.example.outboxpoller.infra.event.KafkaEventPublisher;
import org.example.outboxpoller.infra.event.KafkaOutboxAcknowledgements;
import org.example.outboxpoller.infra.exception.OutboxPollerInfrastructureException;
import org.example.common.outbox.application.port.out.OutboxMessage;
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
    @DisplayName("OutboxMessage를 publish하면 destination으로 payload와 headers를 담은 메시지를 전송한다")
    void publishOutbox_sendsMessage() {
        // given
        OutboxMessage outbox = mock(OutboxMessage.class);

        when(outbox.destination()).thenReturn("chat-outbox-out-0");
        when(outbox.payload()).thenReturn("{\"message\":\"hello\"}");
        when(outbox.partitionKey()).thenReturn("room-1");
        when(outbox.transactionId()).thenReturn("tx-1");
        when(outbox.eventType()).thenReturn("ChatMessageCreatedEvent");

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
        OutboxMessage outbox = mock(OutboxMessage.class);
        when(outbox.destination()).thenReturn("chat-outbox-out-0");
        when(outbox.payload()).thenReturn("{}");
        when(streamBridge.send(eq("chat-outbox-out-0"), any(Message.class))).thenReturn(false);

        assertThatThrownBy(() -> publisher.publish(outbox))
                .isInstanceOf(OutboxPollerInfrastructureException.class)
                .hasMessageContaining("outbox publish failed")
                .hasMessageContaining("destination=chat-outbox-out-0");
    }

    @Test
    @DisplayName("DlqMessage를 publish하면 destination으로 payload와 headers를 담은 메시지를 보내고 ACK 를 돌려준다")
    void publishDlq_sendsMessage() {
        // given
        DlqMessage dlq = mock(DlqMessage.class);

        when(dlq.destination()).thenReturn("chat-dlq-out-0");
        when(dlq.payload()).thenReturn("{\"failed\":\"event\"}");
        when(dlq.partitionKey()).thenReturn("aggregate-1");
        when(dlq.id()).thenReturn(String.valueOf(100));
        when(dlq.transactionId()).thenReturn("tx-2");
        when(dlq.eventType()).thenReturn("ChatMessageFailedEvent");

        CompletableFuture<Void> ack = new CompletableFuture<>();
        when(acknowledgements.send(eq(streamBridge), eq("chat-dlq-out-0"), any(Message.class)))
                .thenReturn(ack);

        ArgumentCaptor<Message<String>> messageCaptor =
                ArgumentCaptor.forClass(Message.class);

        // when
        CompletionStage<Void> published = sut.publish(dlq);

        // then
        assertThat(published).isSameAs(ack);
        verify(acknowledgements).send(eq(streamBridge), eq("chat-dlq-out-0"), messageCaptor.capture());

        Message<String> message = messageCaptor.getValue();

        assertThat(message.getPayload()).isEqualTo("{\"failed\":\"event\"}");
        assertThat(message.getHeaders().get(KafkaHeaders.KEY)).isEqualTo("aggregate-1");
        assertThat(message.getHeaders().get("dlq_id")).isEqualTo(100+"");
        assertThat(message.getHeaders().get("transaction_id")).isEqualTo("tx-2");
        assertThat(message.getHeaders().get("__TypeId__")).isEqualTo("ChatMessageFailedEvent");
    }

    @Test
    @DisplayName("DlqMessage publish 실패 시 예외가 발생한다")
    void publishDlq_throwsExceptionWhenSendFails() {
        // given
        KafkaEventPublisher publisher = new KafkaEventPublisher(streamBridge, new KafkaOutboxAcknowledgements());
        DlqMessage dlq = mock(DlqMessage.class);

        when(dlq.destination()).thenReturn("chat-dlq-out-0");
        when(dlq.payload()).thenReturn("{}");
        when(dlq.partitionKey()).thenReturn("aggregate-1");
        when(dlq.id()).thenReturn(String.valueOf(100));
        when(dlq.transactionId()).thenReturn("tx-2");
        when(dlq.eventType()).thenReturn("ChatMessageFailedEvent");

        when(streamBridge.send(eq("chat-dlq-out-0"), any(Message.class)))
                .thenReturn(false);

        // when & then
        assertThatThrownBy(() -> publisher.publish(dlq))
                .isInstanceOf(OutboxPollerInfrastructureException.class)
                .hasMessageContaining("publish failed")
                .hasMessageContaining("destination=chat-dlq-out-0");

        verify(streamBridge).send(eq("chat-dlq-out-0"), any(Message.class));
    }
}
