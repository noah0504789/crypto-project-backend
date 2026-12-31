package org.example.upbitconnector.adapter.out.metrics

import io.micrometer.core.instrument.Counter
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.Timer
import org.example.upbitconnector.application.port.out.UpbitTickerMetricsPort
import org.springframework.stereotype.Component
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

@Component
class MicrometerUpbitTickerMetricsAdapter(private val meterRegistry: MeterRegistry) : UpbitTickerMetricsPort {

    // 종목당 초당 1건 미만이라 경합은 없지만, 매 건 빌더를 도는 대신 종목별로 한 번만 만든다.
    private val receivedCounters = ConcurrentHashMap<String, Counter>()
    private val publishedCounters = ConcurrentHashMap<String, Counter>()
    private val publishFailedCounters = ConcurrentHashMap<String, Counter>()

    override fun tickerReceived(code: String) {
        receivedCounters.computeIfAbsent(code) {
            newCounter(UpbitMetricNames.TICKER_RECEIVED, "Upbit WebSocket 에서 받은 ticker 수(스로틀 이전)", it)
        }.increment()
    }

    override fun tickerPublished(code: String, elapsedNanos: Long) {
        publishedCounters.computeIfAbsent(code) {
            newCounter(UpbitMetricNames.TICKER_PUBLISHED, "upbit-ticker-event 로 발행에 성공한 ticker 수", it)
        }.increment()
        publishLatency().record(elapsedNanos, TimeUnit.NANOSECONDS)
    }

    override fun tickerPublishFailed(code: String) {
        publishFailedCounters.computeIfAbsent(code) {
            newCounter(UpbitMetricNames.TICKER_PUBLISH_FAILED, "발행에 실패해 건너뛴 ticker 수", it)
        }.increment()
    }

    private fun newCounter(name: String, description: String, code: String): Counter =
        Counter.builder(name)
            .description(description)
            .tag(UpbitMetricNames.TAG_CODE, code)
            .register(meterRegistry)

    // 발행 지연은 Kafka 쪽 성질이라 종목으로 가르지 않는다.
    private fun publishLatency(): Timer =
        Timer.builder(UpbitMetricNames.TICKER_PUBLISH_LATENCY)
            .description("StreamBridge 발행 호출에 걸린 시간")
            .register(meterRegistry)
}
