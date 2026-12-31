package org.example.upbitconnector.adapter.out.upbit

import org.example.common.enums.KafkaMessageType
import org.example.common.event.KafkaEventFactory
import org.example.upbitconnector.application.port.out.UpbitTickerPublishPort
import org.example.upbitconnector.contract.event.UpbitTickerEvent
import org.springframework.cloud.stream.function.StreamBridge
import org.springframework.stereotype.Component
import reactor.core.publisher.Mono
import reactor.core.scheduler.Schedulers

@Component
class KafkaUpbitTickerPublishAdapter(private val streamBridge: StreamBridge) : UpbitTickerPublishPort {

    override fun publish(event: UpbitTickerEvent): Mono<Void> =
        // StreamBridge.send 는 블로킹이라 이벤트 루프에서 부르지 않는다.
        Mono.fromRunnable<Void> { send(event) }
            .subscribeOn(Schedulers.boundedElastic())

    private fun send(event: UpbitTickerEvent) {
        val message = KafkaEventFactory.createEventMessage(event, event.code, KafkaMessageType.UPBIT_TICKER.value)

        check(streamBridge.send(OUTPUT_BINDING, message)) { "Upbit ticker publish failed. code=${event.code}" }
    }

    companion object {
        const val OUTPUT_BINDING = "upbitTickerEvent-out-0"
    }
}
