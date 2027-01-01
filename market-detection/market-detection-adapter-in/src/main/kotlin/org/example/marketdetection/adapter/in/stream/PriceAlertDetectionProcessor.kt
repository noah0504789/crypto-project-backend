package org.example.marketdetection.adapter.`in`.stream

import io.micrometer.core.instrument.Counter
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.Tags
import org.apache.kafka.common.header.internals.RecordHeaders
import org.apache.kafka.streams.processor.api.Processor
import org.apache.kafka.streams.processor.api.ProcessorContext
import org.apache.kafka.streams.processor.api.Record
import org.apache.kafka.streams.state.WindowStore
import org.example.common.enums.KafkaHeaderKey
import org.example.marketdetection.application.dto.PricePoint
import org.example.marketdetection.application.port.`in`.PriceAlertDetectUseCase
import org.example.marketdetection.application.properties.PriceAlertDetectionProperties
import org.example.marketdetection.contract.event.PriceAlertDetectedEvent
import org.example.upbitconnector.contract.event.UpbitTickerEvent
import org.slf4j.LoggerFactory
import java.util.concurrent.atomic.AtomicLong

/** Kafka Streams 글루. 상태 저장소 접근과 결과 forward 만 하고, 탐지 판단은 application 에 맡긴다. */
class PriceAlertDetectionProcessor(
    private val priceAlertDetectUseCase: PriceAlertDetectUseCase,
    private val properties: PriceAlertDetectionProperties,
    private val meterRegistry: MeterRegistry,
    private val eventIdGenerator: () -> String,
) : Processor<String, UpbitTickerEvent, String, PriceAlertDetectedEvent> {

    private val timestampFallbackCounter = counter(
        name = PriceAlertDetectionMetricNames.TIMESTAMP_FALLBACK,
        description = "tradeTimestamp 가 없어 record timestamp 로 stale 판정을 대체한 ticker 수",
    )
    private val staleDiscardedCounter = counter(
        name = PriceAlertDetectionMetricNames.TICKER_STALE,
        description = "stale 판정으로 폐기한 ticker 수",
    )
    private val rejectedCounters = RejectReason.entries.associateWith { reason ->
        counter(
            name = PriceAlertDetectionMetricNames.TICKER_REJECTED,
            description = "isProcessable 탈락으로 건너뛴 ticker 수",
            tags = Tags.of("reason", reason.tag),
        )
    }
    private val fallbackOccurrences = AtomicLong()

    private lateinit var context: ProcessorContext<String, PriceAlertDetectedEvent>
    private lateinit var pricePointStore: WindowStore<String, PricePoint>

    override fun init(context: ProcessorContext<String, PriceAlertDetectedEvent>) {
        this.context = context
        this.pricePointStore = context.getStateStore(properties.store.name)
    }

    override fun process(record: Record<String, UpbitTickerEvent>) {
        if (!isProcessable(record)) return

        val code = record.key()
        val pricePoint = PricePoint(record.value().tradePrice, record.timestamp())

        if (priceAlertDetectUseCase.isStale(staleCheckMs(record))) {
            staleDiscardedCounter.increment()
            return
        }

        val recentPoints = fetchRecentPoints(code, pricePoint.timestamp)

        pricePointStore.put(code, pricePoint, pricePoint.timestamp)

        priceAlertDetectUseCase.detect(code, pricePoint, recentPoints)
            .forEach { event -> forward(record, code, pricePoint, event) }
    }

    private fun isProcessable(record: Record<String, UpbitTickerEvent>): Boolean {
        val reason = rejectReason(record) ?: return true

        rejectedCounters.getValue(reason).increment()
        return false
    }

    private fun rejectReason(record: Record<String, UpbitTickerEvent>): RejectReason? {
        val key: String? = record.key()
        val ticker: UpbitTickerEvent? = record.value()

        return when {
            ticker == null -> RejectReason.VALUE
            key.isNullOrBlank() -> RejectReason.KEY
            ticker.tradePrice == null -> RejectReason.TRADE_PRICE
            else -> null
        }
    }

    /** stale 판정의 age 를 재는 기준점. Event Time(체결 시각)이 없으면 CreateTime 으로 대체한다. */
    private fun staleCheckMs(record: Record<String, UpbitTickerEvent>): Long =
        record.value().tradeTimestamp ?: run {
            timestampFallbackCounter.increment()
            logTimestampFallback(record.key())
            record.timestamp()
        }

    private fun logTimestampFallback(code: String) {
        val occurrences = fallbackOccurrences.incrementAndGet()

        if (occurrences == 1L || occurrences % FALLBACK_LOG_INTERVAL == 0L) {
            log.warn(
                "[price-alert] tradeTimestamp missing, stale check falls back to record CreateTime " +
                    "(producer publish time instead of trade time). code={}, occurrences={}",
                code,
                occurrences,
            )
        }
    }

    private fun fetchRecentPoints(code: String, timestamp: Long): List<PricePoint> {
        val from = timestamp - properties.windowDuration.toMillis()

        return pricePointStore.fetch(code, from, timestamp).use { iterator ->
            iterator.asSequence().map { it.value }.toList()
        }
    }

    private fun forward(
        record: Record<String, UpbitTickerEvent>,
        code: String,
        pricePoint: PricePoint,
        event: PriceAlertDetectedEvent,
    ) {
        val headers = RecordHeaders(record.headers()).apply {
            add(KafkaHeaderKey.EVENT_ID.value(), eventIdGenerator().toByteArray())
        }

        context.forward(Record(code, event, pricePoint.timestamp, headers))
    }

    private fun counter(name: String, description: String, tags: Tags = Tags.empty()): Counter =
        Counter.builder(name)
            .description(description)
            .tags(tags)
            .register(meterRegistry)

    private enum class RejectReason(val tag: String) {
        KEY("key"),
        VALUE("value"),
        TRADE_PRICE("tradePrice"),
    }

    private companion object {

        private val log = LoggerFactory.getLogger(PriceAlertDetectionProcessor::class.java)

        // "6종목 × 7초"라 매 폴백마다 찍으면 상시 로그가 된다. 첫 발생은 바로 알리고, 그 뒤로는
        // 주기적으로만 남겨 추세는 카운터로, 발생 사실은 로그로 각자 확인한다.
        private const val FALLBACK_LOG_INTERVAL = 100L
    }
}
