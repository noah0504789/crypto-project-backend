package org.example.upbitconnector.adapter.out.upbit

import com.fasterxml.jackson.databind.ObjectMapper
import io.micrometer.core.instrument.MeterRegistry
import org.example.grpc.market.GrpcGetEnabledMarketsResponse
import org.example.market.client.MarketClient
import org.example.upbitconnector.adapter.out.metrics.UpbitMetricNames
import org.example.upbitconnector.adapter.out.upbit.dto.UpbitTickerMessage
import org.example.upbitconnector.adapter.out.upbit.dto.UpbitWebsocketRequest
import org.example.upbitconnector.application.port.out.UpbitTickerStreamPort
import org.example.upbitconnector.application.properties.UpbitProperties
import org.example.upbitconnector.contract.event.UpbitTickerEvent
import org.example.upbitconnector.infra.exception.UpbitWebsocketException
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import reactor.core.publisher.Flux
import reactor.core.publisher.Mono
import reactor.netty.http.client.HttpClient
import reactor.netty.http.websocket.WebsocketInbound
import reactor.netty.http.websocket.WebsocketOutbound
import reactor.util.retry.Retry

@Component
class UpbitWebsocketTickerStreamAdapter(
    private val objectMapper: ObjectMapper,
    private val properties: UpbitProperties,
    private val upbitHttpClient: HttpClient,
    private val marketClient: MarketClient,
    private val meterRegistry: MeterRegistry,
) : UpbitTickerStreamPort {

    override fun ticker(): Flux<UpbitTickerEvent> {
        val websocket = properties.websocket

        return upbitHttpClient.websocket()
            .uri(websocket.url)
            .handle(::receiveTicker)
            .doOnSubscribe { logConnecting(websocket) }
            .mapNotNull<UpbitTickerEvent> { frame -> toTickerEvent(frame) }
            // 서버가 정상 종료해도 수집은 계속돼야 한다. 즉시 재구독하면 폭주하므로 최소 백오프를 둔다.
            .repeatWhen { completed ->
                completed
                    .doOnNext { countReconnect(UpbitMetricNames.REASON_COMPLETED) }
                    .delayElements(websocket.reconnectMinBackoff)
            }
            .retryWhen(reconnectBackoff(websocket))
    }

    private fun receiveTicker(inbound: WebsocketInbound, outbound: WebsocketOutbound): Flux<ByteArray> =
        outbound.sendString(subscribePayload())
            .then()
            .thenMany(inbound.receive().asByteArray())

    private fun reconnectBackoff(websocket: UpbitProperties.Websocket): Retry =
        Retry.backoff(Long.MAX_VALUE, websocket.reconnectMinBackoff)
            .maxBackoff(websocket.reconnectMaxBackoff)
            .jitter(0.5)
            .doBeforeRetry(::logRetry)

    private fun logConnecting(websocket: UpbitProperties.Websocket) {
        log.info("[upbit] websocket connecting. url={}", websocket.url)
    }

    private fun logRetry(signal: Retry.RetrySignal) {
        countReconnect(UpbitMetricNames.REASON_ERROR)

        log.warn("[upbit] websocket retry. attempts={}", signal.totalRetries() + 1, signal.failure())
    }

    // 재연결은 드물어 매번 조회해도 부담이 없다.
    private fun countReconnect(reason: String) {
        meterRegistry.counter(UpbitMetricNames.WEBSOCKET_RECONNECT, UpbitMetricNames.TAG_REASON, reason).increment()
    }

    private fun subscribePayload(): Mono<String> =
        Mono.defer { Mono.fromFuture(marketClient.getEnabledMarkets()) }
            .map(::subscribeCodes)
            .map(::serializeSubscribeRequest)

    private fun subscribeCodes(response: GrpcGetEnabledMarketsResponse): List<String> {
        val codes = response.marketsList.map { it.marketCode }.filter { it.isNotBlank() }.distinct()

        check(codes.isNotEmpty()) { "No enabled markets found for Upbit ticker subscription." }

        log.info("[upbit] resolved upbit subscribe codes. codes={}", codes)

        return codes
    }

    private fun serializeSubscribeRequest(codes: List<String>): String =
        try {
            objectMapper.writeValueAsString(UpbitWebsocketRequest.ticker(properties.websocket.ticket, codes))
        } catch (e: Exception) {
            throw UpbitWebsocketException("Failed to serialize upbit websocket request", e)
        }

    private fun toTickerEvent(frame: ByteArray): UpbitTickerEvent? =
        readTickerMessage(frame).takeIf { it.type == TICKER_TYPE }?.toEvent()

    private fun readTickerMessage(frame: ByteArray): UpbitTickerMessage =
        try {
            objectMapper.readValue(frame, UpbitTickerMessage::class.java)
        } catch (e: Exception) {
            throw UpbitWebsocketException("Failed to deserialize upbit websocket message", e)
        }

    private fun UpbitTickerMessage.toEvent(): UpbitTickerEvent = UpbitTickerEvent(
        type = type,
        code = requireNotNull(code) { "Upbit ticker code is missing." },
        openingPrice = openingPrice,
        highPrice = highPrice,
        lowPrice = lowPrice,
        tradePrice = tradePrice,
        prevClosingPrice = prevClosingPrice,
        change = change,
        changePrice = changePrice,
        signedChangePrice = signedChangePrice,
        changeRate = changeRate,
        signedChangeRate = signedChangeRate,
        tradeVolume = tradeVolume,
        accTradeVolume = accTradeVolume,
        accTradeVolume24h = accTradeVolume24h,
        accTradePrice = accTradePrice,
        accTradePrice24h = accTradePrice24h,
        tradeDate = tradeDate,
        tradeTime = tradeTime,
        tradeTimestamp = tradeTimestamp,
        askBid = askBid,
        accAskVolume = accAskVolume,
        accBidVolume = accBidVolume,
        highest52WeekPrice = highest52WeekPrice,
        highest52WeekDate = highest52WeekDate,
        lowest52WeekPrice = lowest52WeekPrice,
        lowest52WeekDate = lowest52WeekDate,
        tradeStatus = tradeStatus,
        marketState = marketState,
        marketStateForIos = marketStateForIos,
        isTradingSuspended = isTradingSuspended,
        delistingDate = delistingDate,
        marketWarning = marketWarning,
        timestamp = timestamp,
        streamType = streamType,
    )

    private companion object {
        private val log = LoggerFactory.getLogger(UpbitWebsocketTickerStreamAdapter::class.java)

        private const val TICKER_TYPE = "ticker"
    }
}
