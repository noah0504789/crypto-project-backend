package org.example.marketdetection.adapter.`in`.stream

import io.micrometer.core.instrument.MeterRegistry
import org.apache.kafka.streams.kstream.KStream
import org.apache.kafka.streams.kstream.Named
import org.apache.kafka.streams.processor.api.ProcessorSupplier
import org.example.common.util.EventIdUtils
import org.example.marketdetection.application.port.`in`.PriceAlertDetectUseCase
import org.example.marketdetection.application.properties.PriceAlertDetectionProperties
import org.example.marketdetection.contract.event.PriceAlertDetectedEvent
import org.example.upbitconnector.contract.event.UpbitTickerEvent
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.util.function.Function

@Configuration
class KafkaMarketDetectionBinder {

    @Bean
    fun priceAlertDetectionProcessor(
        priceAlertDetectUseCase: PriceAlertDetectUseCase,
        properties: PriceAlertDetectionProperties,
        meterRegistry: MeterRegistry,
    ): Function<KStream<String, UpbitTickerEvent>, KStream<String, PriceAlertDetectedEvent>> =
        Function { input ->
            input.process(
                ProcessorSupplier { PriceAlertDetectionProcessor(priceAlertDetectUseCase, properties, meterRegistry, EventIdUtils::generateUUID) },
                Named.`as`("price-alert-detector"),
                properties.store.name,
            )
        }
}
