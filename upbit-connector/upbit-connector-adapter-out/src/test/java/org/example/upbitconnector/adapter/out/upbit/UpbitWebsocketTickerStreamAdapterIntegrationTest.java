package org.example.upbitconnector.adapter.out.upbit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.verify;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.example.grpc.market.GrpcGetEnabledMarketsResponse;
import org.example.grpc.market.GrpcMarket;
import org.example.market.client.MarketClient;
import org.example.upbitconnector.application.properties.UpbitProperties;
import org.example.upbitconnector.contract.event.UpbitTickerEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Mono;
import reactor.netty.DisposableServer;
import reactor.netty.http.client.HttpClient;
import reactor.netty.http.server.HttpServer;
import reactor.test.StepVerifier;

@ExtendWith(MockitoExtension.class)
class UpbitWebsocketTickerStreamAdapterIntegrationTest {

    private static final String TICKER_JSON = """
            {"type":"ticker","code":"KRW-BTC","trade_price":100.0,"trade_timestamp":1000}
            """;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final List<String> subscribeRequests = new CopyOnWriteArrayList<>();

    @Mock private MarketClient marketClient;

    private DisposableServer server;

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.disposeNow();
        }
    }

    @Test
    @DisplayName("활성 마켓을 정리해 구독하고 ticker 메시지를 역직렬화한다")
    void subscribesEnabledMarketsAndDeserializesTicker() throws Exception {
        given(marketClient.getEnabledMarkets())
                .willReturn(markets("KRW-BTC", "", "KRW-ETH", "KRW-BTC"));
        startServer((attempt, inbound, outbound) -> Mono.when(
                        outbound.sendString(Mono.just(TICKER_JSON)).then(),
                        inbound.receive().asString().next().doOnNext(subscribeRequests::add).then())
                .then(Mono.never()));

        StepVerifier.create(adapter().ticker().take(1))
                .assertNext(event -> {
                    assertThat(event.code()).isEqualTo("KRW-BTC");
                    assertThat(event.tradePrice()).isEqualTo(100.0);
                    assertThat(event.tradeTimestamp()).isEqualTo(1_000L);
                })
                .expectComplete()
                .verify(Duration.ofSeconds(5));

        JsonNode actualRequest = objectMapper.readTree(subscribeRequests.get(0));
        JsonNode expectedRequest = objectMapper.readTree("""
                [
                  {"ticket":"test-ticket"},
                  {
                    "type":"ticker",
                    "codes":["KRW-BTC","KRW-ETH"],
                    "is_only_snapshot":false,
                    "is_only_realtime":true
                  }
                ]
                """);

        assertThat(actualRequest).isEqualTo(expectedRequest);
    }

    @Test
    @DisplayName("Upbit ticker 응답의 모든 필드를 upbit-ticker-event 계약으로 옮기고 모르는 필드는 무시한다")
    void convertsEveryTickerFieldToEvent() {
        String fullTickerJson = """
                {"type": "ticker", "code": "code-v", "opening_price": 3.5, "high_price": 4.5, "low_price": 5.5, "trade_price": 6.5, "prev_closing_price": 7.5, "change": "change-v", "change_price": 9.5, "signed_change_price": 10.5, "change_rate": 11.5, "signed_change_rate": 12.5, "trade_volume": 13.5, "acc_trade_volume": 14.5, "acc_trade_volume_24h": 15.5, "acc_trade_price": 16.5, "acc_trade_price_24h": 17.5, "trade_date": "trade_date-v", "trade_time": "trade_time-v", "trade_timestamp": 1020, "ask_bid": "ask_bid-v", "acc_ask_volume": 22.5, "acc_bid_volume": 23.5, "highest_52_week_price": 24.5, "highest_52_week_date": "highest_52_week_date-v", "lowest_52_week_price": 26.5, "lowest_52_week_date": "lowest_52_week_date-v", "trade_status": "trade_status-v", "market_state": "market_state-v", "market_state_for_ios": "market_state_for_ios-v", "is_trading_suspended": true, "delisting_date": "delisting_date-v", "market_warning": "market_warning-v", "timestamp": 1034, "stream_type": "stream_type-v", "unknown_future_field": "ignored"}
                """;
        given(marketClient.getEnabledMarkets()).willReturn(markets("KRW-BTC"));
        startServer((attempt, inbound, outbound) -> outbound.sendString(Mono.just(fullTickerJson)).then().then(Mono.never()));

        StepVerifier.create(adapter().ticker().take(1))
                .assertNext(event -> assertThat(event).isEqualTo(new UpbitTickerEvent(
                        "ticker",
                        "code-v",
                        3.5,
                        4.5,
                        5.5,
                        6.5,
                        7.5,
                        "change-v",
                        9.5,
                        10.5,
                        11.5,
                        12.5,
                        13.5,
                        14.5,
                        15.5,
                        16.5,
                        17.5,
                        "trade_date-v",
                        "trade_time-v",
                        1020L,
                        "ask_bid-v",
                        22.5,
                        23.5,
                        24.5,
                        "highest_52_week_date-v",
                        26.5,
                        "lowest_52_week_date-v",
                        "trade_status-v",
                        "market_state-v",
                        "market_state_for_ios-v",
                        true,
                        "delisting_date-v",
                        "market_warning-v",
                        1034L,
                        "stream_type-v")))
                .expectComplete()
                .verify(Duration.ofSeconds(5));
    }

    @Test
    @DisplayName("WebSocket이 정상 종료되면 활성 마켓을 다시 조회해 재연결한다")
    void reconnectsAfterNormalCompletion() {
        given(marketClient.getEnabledMarkets()).willReturn(markets("KRW-BTC"));
        startServer((attempt, inbound, outbound) -> attempt == 1
                ? outbound.sendClose()
                : sendResponse(outbound, TICKER_JSON));

        StepVerifier.create(adapter().ticker().take(1))
                .expectNextMatches(event -> "KRW-BTC".equals(event.code()))
                .expectComplete()
                .verify(Duration.ofSeconds(5));

        verify(marketClient, atLeast(2)).getEnabledMarkets();
    }

    @Test
    @DisplayName("메시지 역직렬화에 실패하면 backoff 후 재연결한다")
    void reconnectsAfterDeserializationFailure() {
        given(marketClient.getEnabledMarkets()).willReturn(markets("KRW-BTC"));
        startServer((attempt, inbound, outbound) -> sendResponse(outbound, attempt == 1 ? "{" : TICKER_JSON));

        StepVerifier.create(adapter().ticker().take(1))
                .expectNextMatches(event -> "KRW-BTC".equals(event.code()))
                .expectComplete()
                .verify(Duration.ofSeconds(5));

        verify(marketClient, atLeast(2)).getEnabledMarkets();
    }

    private void startServer(WebsocketScenario scenario) {
        AtomicInteger connectionAttempts = new AtomicInteger();

        server = HttpServer.create()
                .port(0)
                .route(routes -> routes.ws(
                        "/websocket/v1",
                        (inbound, outbound) -> scenario.handle(
                                connectionAttempts.incrementAndGet(), inbound, outbound)))
                .bindNow();
    }

    private UpbitWebsocketTickerStreamAdapter adapter() {
        return new UpbitWebsocketTickerStreamAdapter(
                objectMapper,
                properties(),
                HttpClient.create(),
                marketClient,
                new SimpleMeterRegistry());
    }

    private Mono<Void> sendResponse(
            reactor.netty.http.websocket.WebsocketOutbound outbound, String response) {
        return outbound.sendString(Mono.just(response)).neverComplete();
    }

    private UpbitProperties properties() {
        return new UpbitProperties(new UpbitProperties.Websocket(
                "ws://localhost:" + server.port() + "/websocket/v1",
                "test-ticket",
                Duration.ofSeconds(7),
                Duration.ofMillis(10),
                Duration.ofMillis(10)));
    }

    private CompletableFuture<GrpcGetEnabledMarketsResponse> markets(String... codes) {
        GrpcGetEnabledMarketsResponse response = GrpcGetEnabledMarketsResponse.newBuilder()
                .addAllMarkets(List.of(codes).stream()
                        .map(code -> GrpcMarket.newBuilder().setMarketCode(code).build())
                        .toList())
                .build();
        return CompletableFuture.completedFuture(response);
    }

    @FunctionalInterface
    private interface WebsocketScenario {

        Mono<Void> handle(
                int attempt,
                reactor.netty.http.websocket.WebsocketInbound inbound,
                reactor.netty.http.websocket.WebsocketOutbound outbound);
    }
}
