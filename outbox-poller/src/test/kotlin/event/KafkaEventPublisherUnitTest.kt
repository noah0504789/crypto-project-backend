package event

import java.util.concurrent.CompletableFuture
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.example.common.dlq.application.port.out.DlqMessage
import org.example.common.outbox.application.port.out.OutboxMessage
import org.example.outboxpoller.infra.event.KafkaEventPublisher
import org.example.outboxpoller.infra.event.KafkaOutboxAcknowledgements
import org.example.outboxpoller.infra.exception.OutboxPollerInfrastructureException
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.cloud.stream.function.StreamBridge
import org.springframework.kafka.support.KafkaHeaders
import org.springframework.messaging.Message

@ExtendWith(MockitoExtension::class)
class KafkaEventPublisherUnitTest {

    @Mock
    private lateinit var streamBridge: StreamBridge

    @Mock
    private lateinit var acknowledgements: KafkaOutboxAcknowledgements

    private lateinit var sut: KafkaEventPublisher

    @BeforeEach
    fun setUp() {
        sut = KafkaEventPublisher(streamBridge, acknowledgements)
    }

    @Test
    @DisplayName("OutboxMessage를 publish하면 destination으로 payload와 headers를 담은 메시지를 전송한다")
    fun publishOutbox_sendsMessage() {
        // given
        val outbox = mock<OutboxMessage>()

        whenever(outbox.destination).thenReturn("chat-outbox-out-0")
        whenever(outbox.payload).thenReturn("{\"message\":\"hello\"}")
        whenever(outbox.partitionKey).thenReturn("room-1")
        whenever(outbox.transactionId).thenReturn("tx-1")
        whenever(outbox.eventType).thenReturn("ChatMessageCreatedEvent")

        val ack = CompletableFuture<Void>()
        whenever(acknowledgements.send(eq(streamBridge), eq("chat-outbox-out-0"), any<Message<String>>()))
                .thenReturn(ack)

        val messageCaptor = argumentCaptor<Message<String>>()

        // when
        val published = sut.publish(outbox)

        // then
        assertThat(published).isSameAs(ack)
        verify(acknowledgements).send(eq(streamBridge), eq("chat-outbox-out-0"), messageCaptor.capture())

        val message = messageCaptor.firstValue

        assertThat(message.payload).isEqualTo("{\"message\":\"hello\"}")
        assertThat(message.headers[KafkaHeaders.KEY]).isEqualTo("room-1")
        assertThat(message.headers["transaction_id"]).isEqualTo("tx-1")
        assertThat(message.headers["__TypeId__"]).isEqualTo("ChatMessageCreatedEvent")
    }

    @Test
    @DisplayName("StreamBridge가 Outbox 메시지를 수락하지 않으면 발행 실패가 된다")
    fun publishOutbox_throwsExceptionWhenSendFails() {
        val publisher = KafkaEventPublisher(streamBridge, KafkaOutboxAcknowledgements())
        val outbox = mock<OutboxMessage>()
        whenever(outbox.destination).thenReturn("chat-outbox-out-0")
        whenever(outbox.payload).thenReturn("{}")
        whenever(streamBridge.send(eq("chat-outbox-out-0"), any<Message<String>>())).thenReturn(false)

        assertThatThrownBy { publisher.publish(outbox) }
                .isInstanceOf(OutboxPollerInfrastructureException::class.java)
                .hasMessageContaining("outbox publish failed")
                .hasMessageContaining("destination=chat-outbox-out-0")
    }

    @Test
    @DisplayName("DlqMessage를 publish하면 destination으로 payload와 headers를 담은 메시지를 보내고 ACK 를 돌려준다")
    fun publishDlq_sendsMessage() {
        // given
        val dlq = mock<DlqMessage>()

        whenever(dlq.destination).thenReturn("chat-dlq-out-0")
        whenever(dlq.payload).thenReturn("{\"failed\":\"event\"}")
        whenever(dlq.partitionKey).thenReturn("aggregate-1")
        whenever(dlq.id).thenReturn("100")
        whenever(dlq.transactionId).thenReturn("tx-2")
        whenever(dlq.eventType).thenReturn("ChatMessageFailedEvent")

        val ack = CompletableFuture<Void>()
        whenever(acknowledgements.send(eq(streamBridge), eq("chat-dlq-out-0"), any<Message<String>>()))
                .thenReturn(ack)

        val messageCaptor = argumentCaptor<Message<String>>()

        // when
        val published = sut.publish(dlq)

        // then
        assertThat(published).isSameAs(ack)
        verify(acknowledgements).send(eq(streamBridge), eq("chat-dlq-out-0"), messageCaptor.capture())

        val message = messageCaptor.firstValue

        assertThat(message.payload).isEqualTo("{\"failed\":\"event\"}")
        assertThat(message.headers[KafkaHeaders.KEY]).isEqualTo("aggregate-1")
        assertThat(message.headers["dlq_id"]).isEqualTo("100")
        assertThat(message.headers["transaction_id"]).isEqualTo("tx-2")
        assertThat(message.headers["__TypeId__"]).isEqualTo("ChatMessageFailedEvent")
    }

    @Test
    @DisplayName("DlqMessage publish 실패 시 예외가 발생한다")
    fun publishDlq_throwsExceptionWhenSendFails() {
        // given
        val publisher = KafkaEventPublisher(streamBridge, KafkaOutboxAcknowledgements())
        val dlq = mock<DlqMessage>()

        whenever(dlq.destination).thenReturn("chat-dlq-out-0")
        whenever(dlq.payload).thenReturn("{}")
        whenever(dlq.partitionKey).thenReturn("aggregate-1")
        whenever(dlq.id).thenReturn("100")
        whenever(dlq.transactionId).thenReturn("tx-2")
        whenever(dlq.eventType).thenReturn("ChatMessageFailedEvent")

        whenever(streamBridge.send(eq("chat-dlq-out-0"), any<Message<String>>()))
                .thenReturn(false)

        // when & then
        assertThatThrownBy { publisher.publish(dlq) }
                .isInstanceOf(OutboxPollerInfrastructureException::class.java)
                .hasMessageContaining("publish failed")
                .hasMessageContaining("destination=chat-dlq-out-0")

        verify(streamBridge).send(eq("chat-dlq-out-0"), any<Message<String>>())
    }
}
