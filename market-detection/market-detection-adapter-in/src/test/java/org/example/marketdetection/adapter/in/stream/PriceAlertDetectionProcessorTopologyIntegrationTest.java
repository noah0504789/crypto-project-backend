package org.example.marketdetection.adapter.in.stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.lenient;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicInteger;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.apache.kafka.common.serialization.Serdes;
import org.apache.kafka.streams.StreamsBuilder;
import org.apache.kafka.streams.StreamsConfig;
import org.apache.kafka.streams.TestInputTopic;
import org.apache.kafka.streams.TestOutputTopic;
import org.apache.kafka.streams.TopologyTestDriver;
import org.apache.kafka.streams.kstream.Consumed;
import org.apache.kafka.streams.kstream.Named;
import org.apache.kafka.streams.kstream.Produced;
import org.apache.kafka.streams.state.StoreBuilder;
import org.apache.kafka.streams.state.Stores;
import org.apache.kafka.streams.state.WindowStore;
import org.example.common.enums.KafkaHeaderKey;
import org.example.common.time.Clock;
import org.example.marketdetection.application.properties.PriceAlertDetectionProperties;
import org.example.marketdetection.application.service.PriceAlertDetectionService;
import org.example.marketdetection.contract.event.PriceAlertDetectedEvent;
import org.example.marketdetection.application.dto.PricePoint;
import org.example.upbitconnector.contract.event.UpbitTickerEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.support.serializer.JsonSerde;

@ExtendWith(MockitoExtension.class)
class PriceAlertDetectionProcessorTopologyIntegrationTest {

    private static final String INPUT_TOPIC = "upbit-ticker-in";
    private static final String OUTPUT_TOPIC = "price-alert-detected-out";
    private static final String STORE_NAME = "upbit-ticker-store";
    private static final String CODE = "KRW-BTC";

    private final PriceAlertDetectionProperties properties =
            new PriceAlertDetectionProperties(
                    3,
                    Duration.ofSeconds(10),
                    new PriceAlertDetectionProperties.Store(
                            STORE_NAME, Duration.ofMinutes(5), Duration.ofMinutes(3), false));

    @Mock private Clock clock;

    private MeterRegistry meterRegistry;
    private TopologyTestDriver testDriver;
    private TestInputTopic<String, UpbitTickerEvent> inputTopic;
    private TestOutputTopic<String, PriceAlertDetectedEvent> outputTopic;

    @BeforeEach
    void setUp() {
        lenient().when(clock.nowMs()).thenReturn(0L);

        meterRegistry = new SimpleMeterRegistry();

        AtomicInteger eventIds = new AtomicInteger();
        StreamsBuilder builder = new StreamsBuilder();
        builder.addStateStore(pricePointStore());
        builder.stream(INPUT_TOPIC, Consumed.with(Serdes.String(), new JsonSerde<>(UpbitTickerEvent.class)))
                .process(
                        () ->
                                new PriceAlertDetectionProcessor(
                                        new PriceAlertDetectionService(properties, clock), properties, meterRegistry,
                                        () -> "event-" + eventIds.incrementAndGet()),
                        Named.as("price-alert-detector"),
                        STORE_NAME)
                .to(OUTPUT_TOPIC, Produced.with(Serdes.String(), new JsonSerde<>(PriceAlertDetectedEvent.class)));

        testDriver = new TopologyTestDriver(builder.build(), streamsConfig());
        inputTopic =
                testDriver.createInputTopic(
                        INPUT_TOPIC, Serdes.String().serializer(), new JsonSerde<>(UpbitTickerEvent.class).serializer());
        outputTopic =
                testDriver.createOutputTopic(
                        OUTPUT_TOPIC,
                        Serdes.String().deserializer(),
                        new JsonSerde<>(PriceAlertDetectedEvent.class).deserializer());
    }

    @Test
    void detectedEventKeepsTheKafkaJsonFields() throws Exception {
        var event = PriceAlertDetectedEvent.builder()
                .code(CODE)
                .price(110.0)
                .occurredAtMs(1_000L)
                .avgInterval(3)
                .avgPrice(100.0)
                .changeRate(0.1)
                .threshold("PERCENT_3")
                .build();
        try (var serde = new JsonSerde<>(PriceAlertDetectedEvent.class)) {
            byte[] payload = serde.serializer().serialize(OUTPUT_TOPIC, event);
            ObjectMapper mapper = new ObjectMapper();
            assertThat(mapper.readTree(payload)).isEqualTo(mapper.readTree("""
                    {"code":"KRW-BTC","price":110.0,"occurredAtMs":1000,"avgInterval":3,
                     "avgPrice":100.0,"changeRate":0.1,"threshold":"PERCENT_3"}
                    """));
        }
    }

    @AfterEach
    void tearDown() {
        if (testDriver != null) {
            testDriver.close();
        }
    }

    @Test
    @DisplayName("ticker 이벤트가 들어오면 표본을 state store 에 저장한다")
    void process_savesTickerSample() {
        // given & when
        inputTopic.pipeInput(CODE, tickerEvent(100.0, 1_000L), Instant.ofEpochMilli(1_000L));

        // then
        WindowStore<String, PricePoint> store = testDriver.getWindowStore(STORE_NAME);

        try (var iterator = store.fetch(CODE, 0L, 1_000L)) {
            assertThat(iterator.hasNext()).isTrue();

            var saved = iterator.next();

            assertThat(saved.value.price()).isEqualTo(100.0);
            assertThat(saved.value.timestamp()).isEqualTo(1_000L);
        }
    }

    @Test
    @DisplayName("stale 판정과 별개로 Kafka record 시각을 상태와 출력에 사용한다")
    void process_usesKafkaRecordTimestampForStore() {
        // given & when
        inputTopic.pipeInput(CODE, tickerEvent(100.0, 1_000L), Instant.ofEpochMilli(5_000L));
        inputTopic.pipeInput(CODE, tickerEvent(110.0, 6_000L), Instant.ofEpochMilli(9_000L));

        // then
        WindowStore<String, PricePoint> store = testDriver.getWindowStore(STORE_NAME);

        try (var iterator = store.fetch(CODE, 5_000L, 5_000L)) {
            assertThat(iterator.hasNext()).isTrue();
            assertThat(iterator.next().value.timestamp()).isEqualTo(5_000L);
        }

        assertThat(outputTopic.readValuesToList())
                .isNotEmpty()
                .allSatisfy(event -> assertThat(event.occurredAtMs()).isEqualTo(9_000L));
    }

    @Test
    @DisplayName("평균 대비 변동률이 3% 미만이면 이벤트를 발행하지 않는다")
    void process_belowThreshold_publishesNoEvent() {
        // given & when
        inputTopic.pipeInput(CODE, tickerEvent(100.0, 1_000L), Instant.ofEpochMilli(1_000L));
        inputTopic.pipeInput(CODE, tickerEvent(102.0, 2_000L), Instant.ofEpochMilli(2_000L));

        // then
        assertThat(outputTopic.readValuesToList()).isEmpty();
    }

    @Test
    @DisplayName("변동률이 여러 임계를 넘으면 임계마다 이벤트를 발행한다")
    void process_overThreshold_publishesEventPerThreshold() {
        // given
        inputTopic.pipeInput(CODE, tickerEvent(100.0, 1_000L), Instant.ofEpochMilli(1_000L));
        outputTopic.readValuesToList();

        // when
        inputTopic.pipeInput(CODE, tickerEvent(110.0, 2_000L), Instant.ofEpochMilli(2_000L));

        // then
        var records = outputTopic.readRecordsToList();
        List<PriceAlertDetectedEvent> events = records.stream().map(record -> record.value()).toList();

        assertThat(events)
                .extracting(PriceAlertDetectedEvent::threshold)
                .containsExactlyInAnyOrder("PERCENT_3", "PERCENT_5", "PERCENT_7");
        assertThat(records).extracting(record -> record.key()).containsOnly(CODE);
    }

    @Test
    @DisplayName("탐지 이벤트의 event id를 Kafka header로 전달한다")
    void process_addsEventIdHeader() {
        // given & when
        inputTopic.pipeInput(CODE, tickerEvent(100.0, 1_000L), Instant.ofEpochMilli(1_000L));
        inputTopic.pipeInput(CODE, tickerEvent(110.0, 2_000L), Instant.ofEpochMilli(2_000L));

        // then
        var outputRecord = outputTopic.readRecord();
        var eventIdHeader = outputRecord.headers().lastHeader(KafkaHeaderKey.EVENT_ID.value());

        assertThat(eventIdHeader).isNotNull();
        String eventId = new String(eventIdHeader.value(), StandardCharsets.UTF_8);

        assertThat(eventId).isEqualTo("event-1");
    }

    @Test
    @DisplayName("한 번에 여러 이벤트를 발행해도 event id는 레코드마다 다르다")
    void process_publishesDistinctEventIdPerRecord() {
        // given
        inputTopic.pipeInput(CODE, tickerEvent(100.0, 1_000L), Instant.ofEpochMilli(1_000L));
        outputTopic.readRecordsToList();

        // when
        inputTopic.pipeInput(CODE, tickerEvent(110.0, 2_000L), Instant.ofEpochMilli(2_000L));

        // then
        List<String> eventIds = outputTopic.readRecordsToList().stream()
                .map(outputRecord -> outputRecord.headers().lastHeader(KafkaHeaderKey.EVENT_ID.value()))
                .map(header -> new String(header.value(), StandardCharsets.UTF_8))
                .toList();

        assertThat(eventIds).containsExactly("event-1", "event-2", "event-3");
    }

    @Test
    @DisplayName("허용 시간이 지난 이벤트는 처리하지 않는다")
    void process_staleEvent_isIgnored() {
        // given
        given(clock.nowMs()).willReturn(100_000L);

        // when
        inputTopic.pipeInput(CODE, tickerEvent(100.0, 1_000L), Instant.ofEpochMilli(100_000L));

        // then
        assertThat(outputTopic.readValuesToList()).isEmpty();
        assertThat(staleCounter()).isEqualTo(1.0);
    }

    @Test
    @DisplayName("tradeTimestamp 가 없으면 record timestamp 로 폴백하고 지표를 남긴다")
    void process_tradeTimestampMissing_fallsBackAndCountsIt() {
        // given & when
        inputTopic.pipeInput(CODE, tickerEvent(100.0, null), Instant.ofEpochMilli(1_000L));

        // then
        assertThat(fallbackCounter()).isEqualTo(1.0);

        WindowStore<String, PricePoint> store = testDriver.getWindowStore(STORE_NAME);

        try (var iterator = store.fetch(CODE, 0L, 1_000L)) {
            assertThat(iterator.hasNext()).isTrue();
        }
    }

    @Test
    @DisplayName("key 가 비어 있으면 isProcessable 탈락을 key 사유로 센다")
    void process_blankKey_countsRejectedByKey() {
        // given & when
        inputTopic.pipeInput("", tickerEvent(100.0, 1_000L), Instant.ofEpochMilli(1_000L));

        // then
        assertThat(rejectedCounter("key")).isEqualTo(1.0);
        assertThat(outputTopic.readValuesToList()).isEmpty();
    }

    @Test
    @DisplayName("value 가 없으면 isProcessable 탈락을 value 사유로 센다")
    void process_nullValue_countsRejectedByValue() {
        // given & when
        inputTopic.pipeInput(CODE, null, Instant.ofEpochMilli(1_000L));

        // then
        assertThat(rejectedCounter("value")).isEqualTo(1.0);
    }

    @Test
    @DisplayName("tradePrice 가 없으면 isProcessable 탈락을 tradePrice 사유로 센다")
    void process_missingTradePrice_countsRejectedByTradePrice() {
        // given & when
        inputTopic.pipeInput(CODE, tickerEvent(null, 1_000L), Instant.ofEpochMilli(1_000L));

        // then
        assertThat(rejectedCounter("tradePrice")).isEqualTo(1.0);
    }

    private double fallbackCounter() {
        return meterRegistry.counter(PriceAlertDetectionMetricNames.TIMESTAMP_FALLBACK).count();
    }

    private double staleCounter() {
        return meterRegistry.counter(PriceAlertDetectionMetricNames.TICKER_STALE).count();
    }

    private double rejectedCounter(String reason) {
        return meterRegistry.counter(PriceAlertDetectionMetricNames.TICKER_REJECTED, "reason", reason).count();
    }

    private StoreBuilder<WindowStore<String, PricePoint>> pricePointStore() {
        return Stores.windowStoreBuilder(
                Stores.persistentWindowStore(
                        STORE_NAME, Duration.ofMinutes(5), Duration.ofMinutes(3), false),
                Serdes.String(),
                new JsonSerde<>(PricePoint.class));
    }

    private Properties streamsConfig() {
        Properties config = new Properties();
        config.put(StreamsConfig.APPLICATION_ID_CONFIG, "price-alert-detection-test");
        config.put(StreamsConfig.BOOTSTRAP_SERVERS_CONFIG, "dummy:1234");

        return config;
    }

    private UpbitTickerEvent tickerEvent(Double tradePrice, Long tradeTimestamp) {
        return new UpbitTickerEvent(
                "ticker", CODE, null, null, null, tradePrice, null, null, null, null, null, null,
                null, null, null, null, null, null, null, tradeTimestamp, null, null, null, null,
                null, null, null, null, null, null, null, null, null, tradeTimestamp, null);
    }
}
