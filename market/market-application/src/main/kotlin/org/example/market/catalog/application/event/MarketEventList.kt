package org.example.market.catalog.application.event

import org.example.common.outbox.domain.event.AbstractOutboxEvent
import org.example.common.outbox.domain.event.AbstractOutboxEventList

class MarketEventList private constructor() : AbstractOutboxEventList() {

    companion object {

        fun of(vararg events: AbstractOutboxEvent): MarketEventList = of(::MarketEventList, *events)
    }
}
