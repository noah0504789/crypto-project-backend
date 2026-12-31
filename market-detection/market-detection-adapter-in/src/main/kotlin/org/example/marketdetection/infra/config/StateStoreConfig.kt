package org.example.marketdetection.infra.config

import org.apache.kafka.common.serialization.Serdes
import org.apache.kafka.streams.state.StoreBuilder
import org.apache.kafka.streams.state.Stores
import org.apache.kafka.streams.state.WindowStore
import org.example.marketdetection.application.dto.PricePoint
import org.example.marketdetection.application.properties.PriceAlertDetectionProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.kafka.support.serializer.JsonSerde

@Configuration
class StateStoreConfig(private val properties: PriceAlertDetectionProperties) {

    @Bean
    fun pricePointStore(): StoreBuilder<WindowStore<String, PricePoint>> {
        val store = properties.store

        return Stores.windowStoreBuilder(
            Stores.persistentWindowStore(store.name, store.retention, store.windowSize, store.retainDuplicates),
            Serdes.String(),
            JsonSerde(PricePoint::class.java),
        )
    }
}
