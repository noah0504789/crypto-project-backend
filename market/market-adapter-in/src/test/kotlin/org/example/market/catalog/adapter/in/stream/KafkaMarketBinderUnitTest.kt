package org.example.market.catalog.adapter.`in`.stream

import org.assertj.core.api.Assertions.assertThat
import org.example.common.event.HandleableEvent
import org.example.market.catalog.application.event.MarketCatalogChangedBroadcastEvent
import org.example.market.catalog.application.port.`in`.MarketEventHandler
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.springframework.messaging.Message
import org.springframework.messaging.support.MessageBuilder

class KafkaMarketBinderUnitTest {

    private val handler = mock(MarketEventHandler::class.java)
    private val consumer = KafkaMarketBinder().marketCatalogChangedBroadcastEventConsumer(handler)
    private val event = MarketCatalogChangedBroadcastEvent.of()

    @Test
    @DisplayName("이벤트와 transaction_id 헤더를 핸들러에 넘긴다")
    fun passesEventAndTransactionId() {
        consumer.accept(message(event, "tx-1"))

        verify(handler).handle(event, "tx-1")
    }

    @Test
    @DisplayName("transaction_id 헤더가 없어도 처리한다")
    fun handlesMissingTransactionId() {
        consumer.accept(message(event, null))

        verify(handler).handle(event, "null")
    }

    @Test
    @DisplayName("Spring Cloud Stream 이 읽는 소비자 타입은 Message 로 감싼 이벤트다")
    fun keepsConsumerType() {
        val method = KafkaMarketBinder::class.java.methods.single { it.name == "marketCatalogChangedBroadcastEventConsumer" }

        assertThat(method.genericReturnType.typeName).isEqualTo(
            "java.util.function.Consumer<org.springframework.messaging.Message<org.example.common.event.HandleableEvent<" +
                "org.example.market.catalog.application.port.in.MarketEventHandler>>>",
        )
    }

    private fun message(event: HandleableEvent<MarketEventHandler>, txId: String?): Message<HandleableEvent<MarketEventHandler>> =
        MessageBuilder.withPayload(event).setHeader("transaction_id", txId).build()
}
