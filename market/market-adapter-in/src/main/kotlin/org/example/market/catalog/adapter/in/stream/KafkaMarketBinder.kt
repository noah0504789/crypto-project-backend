package org.example.market.catalog.adapter.`in`.stream

import org.example.common.enums.KafkaHeaderKey
import org.example.common.event.HandleableEvent
import org.example.market.catalog.application.port.`in`.MarketEventHandler
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.messaging.Message
import java.util.function.Consumer

@Configuration
class KafkaMarketBinder {

    @Bean
    fun marketCatalogChangedBroadcastEventConsumer(
        handler: MarketEventHandler,
    ): Consumer<Message<HandleableEvent<MarketEventHandler>>> = Consumer { message ->
        message.payload.handle(handler, "${message.headers[KafkaHeaderKey.TRANSACTION_ID.value()]}")
    }
}
