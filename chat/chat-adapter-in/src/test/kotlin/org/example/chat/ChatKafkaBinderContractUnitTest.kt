package org.example.chat

import org.assertj.core.api.Assertions.assertThat
import org.example.chat.chatmessage.adapter.`in`.stream.KafkaChatMessageBinder
import org.example.chat.chatmessage.application.port.`in`.ChatMessageEventHandler
import org.example.chat.chatmessage.application.port.out.ChatMessageMetricsPort
import org.example.chat.chatroom.adapter.`in`.stream.KafkaChatRoomBinder
import org.example.chat.chatroom.application.port.`in`.ChatRoomEventHandler
import org.example.common.event.HandleableEvent
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.Mockito.any
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.mock
import org.mockito.Mockito.verifyNoInteractions
import org.springframework.messaging.support.GenericMessage

class ChatKafkaBinderContractUnitTest {

    @Test
    @DisplayName("Spring Cloud Stream 이 역직렬화에 쓰는 소비 함수의 타입을 유지한다")
    fun keepsConsumerTypes() {
        val types = listOf(KafkaChatMessageBinder::class.java, KafkaChatRoomBinder::class.java)
            .flatMap { it.declaredMethods.toList() }
            .filter { it.name.endsWith("Consumer") }
            .associate { method -> method.name to method.genericReturnType.typeName.replace(PACKAGE, "") }

        assertThat(types).isEqualTo(
            mapOf(
                "chatMessageEventConsumer" to consumer("java.util.List<HandleableEvent<ChatMessageEventHandler>>"),
                "chatMessageCacheEventConsumer" to consumer("HandleableEvent<ChatMessageCacheRefillHandler>"),
                "chatMessageDlqEventConsumer" to consumer("RecoverableEvent<ChatMessageDlqHandler>"),
                "chatRoomEventConsumer" to consumer("HandleableEvent<ChatRoomEventHandler>"),
                "chatRoomDlqEventConsumer" to consumer("RecoverableEvent<ChatRoomDlqHandler>"),
            ),
        )
    }

    @Test
    @DisplayName("빈 묶음은 처리하지 않는다")
    fun ignoresEmptyBatch() {
        val handler = mock(ChatMessageEventHandler::class.java)
        val metrics = mock(ChatMessageMetricsPort::class.java)
        doAnswer { it.getArgument<Runnable>(0).run() }.`when`(metrics).recordHandler(anyArg())

        KafkaChatMessageBinder().chatMessageEventConsumer(handler, metrics).accept(GenericMessage(listOf()))

        verifyNoInteractions(handler)
    }

    @Test
    @DisplayName("transaction_id 헤더가 없으면 문자열 null 을 넘긴다")
    fun passesMissingTransactionId() {
        var received: String? = null
        val event = HandleableEvent<ChatRoomEventHandler> { _, txId -> received = txId }

        KafkaChatRoomBinder().chatRoomEventConsumer(mock(ChatRoomEventHandler::class.java)).accept(GenericMessage(event))

        assertThat(received).isEqualTo("null")
    }

    private fun consumer(payload: String) =
        "java.util.function.Consumer<org.springframework.messaging.Message<$payload>>"

    @Suppress("UNCHECKED_CAST")
    private fun <T> anyArg(): T = any<T>() as T

    private companion object {
        val PACKAGE = Regex("""org\.example\.[a-z.]+(?=[A-Z])""")
    }
}
