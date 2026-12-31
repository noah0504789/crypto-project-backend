package org.example.upbitconnector.application.service

import org.example.common.time.Clock
import org.example.upbitconnector.application.port.out.UpbitTickerMetricsPort
import org.example.upbitconnector.application.port.out.UpbitTickerPublishPort
import org.example.upbitconnector.application.port.out.UpbitTickerStreamPort
import org.example.upbitconnector.application.properties.UpbitProperties
import org.example.upbitconnector.contract.event.UpbitTickerEvent
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import reactor.core.publisher.Flux
import reactor.core.publisher.Mono

@Service
class UpbitTickerCollectService(
    private val tickerStreamPort: UpbitTickerStreamPort,
    private val tickerPublishPort: UpbitTickerPublishPort,
    private val tickerMetricsPort: UpbitTickerMetricsPort,
    private val properties: UpbitProperties,
    private val clock: Clock,
) {

    fun collect(): Mono<Void> = collect(tickerStreamPort.ticker()).then()

    fun collect(source: Flux<UpbitTickerEvent>): Flux<UpbitTickerEvent> =
        // 스로틀 이전에 센다. 발행 수와 함께 보면 구간마다 몇 건이 접혔는지 나온다.
        source.doOnNext { event -> tickerMetricsPort.tickerReceived(event.code) }
            .groupBy { event -> event.code }
            // groupBy로 만든 모든 종목 그룹을 바로 구독해야 원본 스트림이 멈추지 않는다.
            .flatMap({ codeGroup -> throttle(codeGroup) }, Int.MAX_VALUE)

    private fun throttle(codeGroup: Flux<UpbitTickerEvent>): Flux<UpbitTickerEvent> =
        codeGroup
            .sample(properties.websocket.tickerPublishInterval)
            .onBackpressureLatest()
            .concatMap { event -> publish(event) }

    private fun publish(event: UpbitTickerEvent): Mono<UpbitTickerEvent> {
        log.debug("[upbit] ticker. code={} price={}", event.code, event.tradePrice)

        // 한 종목의 발행 실패가 전체 수집을 끊지 않는다. 시세는 다음 구간 값으로 곧 대체된다.
        return Mono.defer { publishWithMetrics(event) }
            .onErrorComplete()
            .thenReturn(event)
    }

    private fun publishWithMetrics(event: UpbitTickerEvent): Mono<Void> {
        val startedAt = clock.monotonicTimeNanos()

        return tickerPublishPort.publish(event)
            .doOnSuccess { tickerMetricsPort.tickerPublished(event.code, clock.monotonicTimeNanos() - startedAt) }
            .doOnError { error ->
                tickerMetricsPort.tickerPublishFailed(event.code)
                log.error("[upbit] ticker publish failed. code={}", event.code, error)
            }
    }

    private companion object {
        private val log = LoggerFactory.getLogger(UpbitTickerCollectService::class.java)
    }
}
