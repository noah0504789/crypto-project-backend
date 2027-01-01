package org.example.marketdetection.adapter.`in`.stream

import com.fasterxml.jackson.databind.ObjectMapper
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import java.nio.charset.StandardCharsets
import java.time.Duration
import java.time.Instant
import java.util.Properties
import java.util.concurrent.atomic.AtomicInteger
import org.apache.kafka.common.serialization.Serdes
import org.apache.kafka.streams.StreamsBuilder
import org.apache.kafka.streams.StreamsConfig
import org.apache.kafka.streams.TestInputTopic
import org.apache.kafka.streams.TestOutputTopic
import org.apache.kafka.streams.TopologyTestDriver
import org.apache.kafka.streams.kstream.Consumed
import org.apache.kafka.streams.kstream.Named
import org.apache.kafka.streams.kstream.Produced
import org.apache.kafka.streams.processor.api.ProcessorSupplier
import org.apache.kafka.streams.state.StoreBuilder
import org.apache.kafka.streams.state.Stores
import org.apache.kafka.streams.state.WindowStore
import org.assertj.core.api.Assertions.assertThat
import org.example.common.enums.KafkaHeaderKey
import org.example.common.time.Clock
import org.example.marketdetection.application.dto.PricePoint
import org.example.marketdetection.application.properties.PriceAlertDetectionProperties
import org.example.marketdetection.application.service.PriceAlertDetectionService
import org.example.marketdetection.contract.event.PriceAlertDetectedEvent
import org.example.upbitconnector.contract.event.UpbitTickerEvent
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.BDDMockito.given
import org.mockito.Mock
import org.mockito.Mockito.lenient
import org.mockito.junit.jupiter.MockitoExtension
import org.springframework.kafka.support.serializer.JsonSerde

@ExtendWith(MockitoExtension::class)
class PriceAlertDetectionProcessorTopologyIntegrationTest {

    private val properties = PriceAlertDetectionProperties(
        windowMinutes = 3,
        maxEventAge = Duration.ofSeconds(10),
        store = PriceAlertDetectionProperties.Store(
            name = STORE_NAME,
            retention = Duration.ofMinutes(5),
            windowSize = Duration.ofMinutes(3),
        ),
    )

    @Mock
    private lateinit var clock: Clock

    private lateinit var meterRegistry: MeterRegistry
    private lateinit var testDriver: TopologyTestDriver
    private lateinit var inputTopic: TestInputTopic<String, UpbitTickerEvent>
    private lateinit var outputTopic: TestOutputTopic<String, PriceAlertDetectedEvent>

    @BeforeEach
    fun setUp() {
        lenient().`when`(clock.nowMs()).thenReturn(0L)

        meterRegistry = SimpleMeterRegistry()

        val eventIds = AtomicInteger()
        val builder = StreamsBuilder()
        builder.addStateStore(pricePointStore())
        builder.stream(INPUT_TOPIC, Consumed.with(Serdes.String(), JsonSerde(UpbitTickerEvent::class.java)))
            .process(
                ProcessorSupplier {
                    PriceAlertDetectionProcessor(PriceAlertDetectionService(properties, clock), properties, meterRegistry) {
                        "event-${eventIds.incrementAndGet()}"
                    }
                },
                Named.`as`("price-alert-detector"),
                STORE_NAME,
            )
            .to(OUTPUT_TOPIC, Produced.with(Serdes.String(), JsonSerde(PriceAlertDetectedEvent::class.java)))

        testDriver = TopologyTestDriver(builder.build(), streamsConfig())
        inputTopic = testDriver.createInputTopic(INPUT_TOPIC, Serdes.String().serializer(), JsonSerde(UpbitTickerEvent::class.java).serializer())
        outputTopic = testDriver.createOutputTopic(OUTPUT_TOPIC, Serdes.String().deserializer(), JsonSerde(PriceAlertDetectedEvent::class.java).deserializer())
    }

    @Test
    fun detectedEventKeepsTheKafkaJsonFields() {
        val event = PriceAlertDetectedEvent.builder()
            .code(CODE)
            .price(110.0)
            .occurredAtMs(1_000L)
            .avgInterval(3)
            .avgPrice(100.0)
            .changeRate(0.1)
            .threshold("PERCENT_3")
            .build()
        JsonSerde(PriceAlertDetectedEvent::class.java).use { serde ->
            val payload = serde.serializer().serialize(OUTPUT_TOPIC, event)
            val mapper = ObjectMapper()
            val expected = """
                {"code":"KRW-BTC","price":110.0,"occurredAtMs":1000,"avgInterval":3,
                 "avgPrice":100.0,"changeRate":0.1,"threshold":"PERCENT_3"}
            """
            assertThat(mapper.readTree(payload)).isEqualTo(mapper.readTree(expected))
        }
    }

    @AfterEach
    fun tearDown() {
        if (::testDriver.isInitialized) {
            testDriver.close()
        }
    }

    @Test
    @DisplayName("ticker 이벤트가 들어오면 표본을 state store 에 저장한다")
    fun process_savesTickerSample() {
        // given & when
        inputTopic.pipeInput(CODE, tickerEvent(tradePrice = 100.0, tradeTimestamp = 1_000L), Instant.ofEpochMilli(1_000L))

        // then
        val store = testDriver.getWindowStore<String, PricePoint>(STORE_NAME)

        store.fetch(CODE, 0L, 1_000L).use { iterator ->
            assertThat(iterator.hasNext()).isTrue()

            val saved = iterator.next()

            assertThat(saved.value.price).isEqualTo(100.0)
            assertThat(saved.value.timestamp).isEqualTo(1_000L)
        }
    }

    @Test
    @DisplayName("stale 판정과 별개로 Kafka record 시각을 상태와 출력에 사용한다")
    fun process_usesKafkaRecordTimestampForStore() {
        // given & when
        inputTopic.pipeInput(CODE, tickerEvent(tradePrice = 100.0, tradeTimestamp = 1_000L), Instant.ofEpochMilli(5_000L))
        inputTopic.pipeInput(CODE, tickerEvent(tradePrice = 110.0, tradeTimestamp = 6_000L), Instant.ofEpochMilli(9_000L))

        // then
        val store = testDriver.getWindowStore<String, PricePoint>(STORE_NAME)

        store.fetch(CODE, 5_000L, 5_000L).use { iterator ->
            assertThat(iterator.hasNext()).isTrue()
            assertThat(iterator.next().value.timestamp).isEqualTo(5_000L)
        }

        assertThat(outputTopic.readValuesToList())
            .isNotEmpty()
            .allSatisfy { event -> assertThat(event.occurredAtMs).isEqualTo(9_000L) }
    }

    @Test
    @DisplayName("평균 대비 변동률이 3% 미만이면 이벤트를 발행하지 않는다")
    fun process_belowThreshold_publishesNoEvent() {
        // given & when
        inputTopic.pipeInput(CODE, tickerEvent(tradePrice = 100.0, tradeTimestamp = 1_000L), Instant.ofEpochMilli(1_000L))
        inputTopic.pipeInput(CODE, tickerEvent(tradePrice = 102.0, tradeTimestamp = 2_000L), Instant.ofEpochMilli(2_000L))

        // then
        assertThat(outputTopic.readValuesToList()).isEmpty()
    }

    @Test
    @DisplayName("변동률이 여러 임계를 넘으면 임계마다 이벤트를 발행한다")
    fun process_overThreshold_publishesEventPerThreshold() {
        // given
        inputTopic.pipeInput(CODE, tickerEvent(tradePrice = 100.0, tradeTimestamp = 1_000L), Instant.ofEpochMilli(1_000L))
        outputTopic.readValuesToList()

        // when
        inputTopic.pipeInput(CODE, tickerEvent(tradePrice = 110.0, tradeTimestamp = 2_000L), Instant.ofEpochMilli(2_000L))

        // then
        val records = outputTopic.readRecordsToList()
        val events = records.map { it.value() }

        assertThat(events.map { it.threshold })
            .containsExactlyInAnyOrder("PERCENT_3", "PERCENT_5", "PERCENT_7")
        assertThat(records.map { it.key() }).containsOnly(CODE)
    }

    @Test
    @DisplayName("탐지 이벤트의 event id를 Kafka header로 전달한다")
    fun process_addsEventIdHeader() {
        // given & when
        inputTopic.pipeInput(CODE, tickerEvent(tradePrice = 100.0, tradeTimestamp = 1_000L), Instant.ofEpochMilli(1_000L))
        inputTopic.pipeInput(CODE, tickerEvent(tradePrice = 110.0, tradeTimestamp = 2_000L), Instant.ofEpochMilli(2_000L))

        // then
        val outputRecord = outputTopic.readRecord()
        val eventIdHeader = outputRecord.headers().lastHeader(KafkaHeaderKey.EVENT_ID.value())

        assertThat(eventIdHeader).isNotNull()
        val eventId = String(eventIdHeader.value(), StandardCharsets.UTF_8)

        assertThat(eventId).isEqualTo("event-1")
    }

    @Test
    @DisplayName("한 번에 여러 이벤트를 발행해도 event id는 레코드마다 다르다")
    fun process_publishesDistinctEventIdPerRecord() {
        // given
        inputTopic.pipeInput(CODE, tickerEvent(tradePrice = 100.0, tradeTimestamp = 1_000L), Instant.ofEpochMilli(1_000L))
        outputTopic.readRecordsToList()

        // when
        inputTopic.pipeInput(CODE, tickerEvent(tradePrice = 110.0, tradeTimestamp = 2_000L), Instant.ofEpochMilli(2_000L))

        // then
        val eventIds = outputTopic.readRecordsToList()
            .map { it.headers().lastHeader(KafkaHeaderKey.EVENT_ID.value()) }
            .map { String(it.value(), StandardCharsets.UTF_8) }

        assertThat(eventIds).containsExactly("event-1", "event-2", "event-3")
    }

    @Test
    @DisplayName("허용 시간이 지난 이벤트는 처리하지 않는다")
    fun process_staleEvent_isIgnored() {
        // given
        given(clock.nowMs()).willReturn(100_000L)

        // when
        inputTopic.pipeInput(CODE, tickerEvent(tradePrice = 100.0, tradeTimestamp = 1_000L), Instant.ofEpochMilli(100_000L))

        // then
        assertThat(outputTopic.readValuesToList()).isEmpty()
        assertThat(staleCounter()).isEqualTo(1.0)
    }

    @Test
    @DisplayName("tradeTimestamp 가 없으면 record timestamp 로 폴백하고 지표를 남긴다")
    fun process_tradeTimestampMissing_fallsBackAndCountsIt() {
        // given & when
        inputTopic.pipeInput(CODE, tickerEvent(tradePrice = 100.0, tradeTimestamp = null), Instant.ofEpochMilli(1_000L))

        // then
        assertThat(fallbackCounter()).isEqualTo(1.0)

        val store = testDriver.getWindowStore<String, PricePoint>(STORE_NAME)

        store.fetch(CODE, 0L, 1_000L).use { iterator ->
            assertThat(iterator.hasNext()).isTrue()
        }
    }

    @Test
    @DisplayName("key 가 비어 있으면 isProcessable 탈락을 key 사유로 센다")
    fun process_blankKey_countsRejectedByKey() {
        // given & when
        inputTopic.pipeInput("", tickerEvent(tradePrice = 100.0, tradeTimestamp = 1_000L), Instant.ofEpochMilli(1_000L))

        // then
        assertThat(rejectedCounter("key")).isEqualTo(1.0)
        assertThat(outputTopic.readValuesToList()).isEmpty()
    }

    @Test
    @DisplayName("value 가 없으면 isProcessable 탈락을 value 사유로 센다")
    fun process_nullValue_countsRejectedByValue() {
        // given & when
        inputTopic.pipeInput(CODE, null, Instant.ofEpochMilli(1_000L))

        // then
        assertThat(rejectedCounter("value")).isEqualTo(1.0)
    }

    @Test
    @DisplayName("tradePrice 가 없으면 isProcessable 탈락을 tradePrice 사유로 센다")
    fun process_missingTradePrice_countsRejectedByTradePrice() {
        // given & when
        inputTopic.pipeInput(CODE, tickerEvent(tradePrice = null, tradeTimestamp = 1_000L), Instant.ofEpochMilli(1_000L))

        // then
        assertThat(rejectedCounter("tradePrice")).isEqualTo(1.0)
    }

    private fun fallbackCounter(): Double =
        meterRegistry.counter(PriceAlertDetectionMetricNames.TIMESTAMP_FALLBACK).count()

    private fun staleCounter(): Double =
        meterRegistry.counter(PriceAlertDetectionMetricNames.TICKER_STALE).count()

    private fun rejectedCounter(reason: String): Double =
        meterRegistry.counter(PriceAlertDetectionMetricNames.TICKER_REJECTED, "reason", reason).count()

    private fun pricePointStore(): StoreBuilder<WindowStore<String, PricePoint>> {
        return Stores.windowStoreBuilder(
            Stores.persistentWindowStore(STORE_NAME, Duration.ofMinutes(5), Duration.ofMinutes(3), false),
            Serdes.String(),
            JsonSerde(PricePoint::class.java),
        )
    }

    private fun streamsConfig(): Properties {
        val config = Properties()
        config.put(StreamsConfig.APPLICATION_ID_CONFIG, "price-alert-detection-test")
        config.put(StreamsConfig.BOOTSTRAP_SERVERS_CONFIG, "dummy:1234")

        return config
    }

    private fun tickerEvent(tradePrice: Double?, tradeTimestamp: Long?): UpbitTickerEvent {
        return UpbitTickerEvent(
            type = "ticker",
            code = CODE,
            openingPrice = null,
            highPrice = null,
            lowPrice = null,
            tradePrice = tradePrice,
            prevClosingPrice = null,
            change = null,
            changePrice = null,
            signedChangePrice = null,
            changeRate = null,
            signedChangeRate = null,
            tradeVolume = null,
            accTradeVolume = null,
            accTradeVolume24h = null,
            accTradePrice = null,
            accTradePrice24h = null,
            tradeDate = null,
            tradeTime = null,
            tradeTimestamp = tradeTimestamp,
            askBid = null,
            accAskVolume = null,
            accBidVolume = null,
            highest52WeekPrice = null,
            highest52WeekDate = null,
            lowest52WeekPrice = null,
            lowest52WeekDate = null,
            tradeStatus = null,
            marketState = null,
            marketStateForIos = null,
            isTradingSuspended = null,
            delistingDate = null,
            marketWarning = null,
            timestamp = tradeTimestamp,
            streamType = null,
        )
    }

    private companion object {
        private const val INPUT_TOPIC = "upbit-ticker-in"
        private const val OUTPUT_TOPIC = "price-alert-detected-out"
        private const val STORE_NAME = "upbit-ticker-store"
        private const val CODE = "KRW-BTC"
    }
}
