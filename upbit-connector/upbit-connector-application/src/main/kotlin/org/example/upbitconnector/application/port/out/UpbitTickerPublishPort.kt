package org.example.upbitconnector.application.port.out

import org.example.upbitconnector.contract.event.UpbitTickerEvent
import reactor.core.publisher.Mono

interface UpbitTickerPublishPort {

    fun publish(event: UpbitTickerEvent): Mono<Void>
}
