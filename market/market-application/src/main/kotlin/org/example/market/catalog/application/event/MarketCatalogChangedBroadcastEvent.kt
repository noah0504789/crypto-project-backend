package org.example.market.catalog.application.event

import com.fasterxml.jackson.annotation.JsonCreator
import org.example.common.enums.KafkaMessageType
import org.example.common.enums.KafkaTopic
import org.example.common.event.HandleableEvent
import org.example.common.outbox.domain.OutboxDispatchType
import org.example.common.outbox.domain.OutboxDomainType
import org.example.common.outbox.domain.event.AbstractOutboxEvent
import org.example.market.catalog.application.port.`in`.MarketEventHandler

class MarketCatalogChangedBroadcastEvent @JsonCreator constructor() :
    AbstractOutboxEvent(KafkaTopic.MARKET_CATALOG_CHANGED_BROADCAST.topicName, "MARKET_LIST", "MARKET_LIST"),
    HandleableEvent<MarketEventHandler> {

    override fun getDispatchType(): OutboxDispatchType = OutboxDispatchType.BROADCAST

    override fun getMessageType(): String = KafkaMessageType.MARKET_CATALOG_CHANGED_BROADCAST.value

    override fun getDomainType(): OutboxDomainType = OutboxDomainType.MARKET

    override fun handle(handler: MarketEventHandler, txId: String) {
        handler.handle(this, txId)
    }

    override fun toString(): String = "MarketCatalogChangedBroadcastEvent()"

    companion object {

        @JvmStatic
        fun of(): MarketCatalogChangedBroadcastEvent = MarketCatalogChangedBroadcastEvent()
    }
}
