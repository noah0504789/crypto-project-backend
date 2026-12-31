package org.example.apigateway.config

import org.assertj.core.api.Assertions.assertThat
import org.example.apigateway.ratelimit.RateLimitConfig
import org.example.common.test.config.TestBootApplication
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.autoconfigure.EnableAutoConfiguration
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.cloud.gateway.route.RouteLocator
import org.springframework.http.HttpMethod
import org.springframework.mock.http.server.reactive.MockServerHttpRequest
import org.springframework.mock.web.server.MockServerWebExchange
import reactor.core.publisher.Flux
import reactor.core.publisher.Mono

@SpringBootTest(
    classes = [
        TestBootApplication::class,
        ReactiveRouteConfig::class,
        RateLimitConfig::class,
        TestPropertiesConfig::class,
        TestFailingRedisConfig::class,
    ],
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
)
@EnableAutoConfiguration
class ReactiveRouteMatchingIntegrationTest(@Autowired private val routeLocators: List<RouteLocator>) {

    @ParameterizedTest(name = "{0} {1} -> {2}")
    @CsvSource(
        "GET, /oauth2/authorization/google, oauth2-authorization-route",
        "POST, /oauth2/authorization/google, oauth2-client-route",
        "GET, /login/oauth2/code/google, oauth2-callback-route",
        "POST, /auth/refresh, token-refresh-route",
        "GET, /auth/refresh, oauth2-client-route",
        "POST, /auth/logout, logout-route",
        "POST, /user/sign-up, user-sign-up-route",
        "PATCH, /user/me/profile, user-command-route",
        "GET, /user/me/profile, user-query-route",
        "GET, /user/user-1/profile, user-query-route",
        "GET, /user/other, user-route",
        "GET, /ws-native, ws-native-upgrade",
        "GET, /ws-native/a, ws-native-upgrade",
        "GET, /ws-sockjs/info, ws-http",
        "POST, /msg/chat.send, sockjs-route",
        "PUT, /price-alerts, market-command-route",
        "DELETE, /price-alerts/1, market-command-route",
        "GET, /price-alerts/me, market-query-route",
        "GET, /markets, market-public-query-route",
        "GET, /markets/KRW-BTC, market-public-query-route",
        "POST, /markets, market-route",
        "PATCH, /notifications/1/read, notification-command-route",
        "GET, /notifications/me, notification-query-route",
        "DELETE, /notifications/1, notification-route",
        "POST, /chat/room, chat-command-route",
        "PATCH, /chat/room/1, chat-command-route",
        "POST, /chat/room/1/members, chat-command-route",
        "PUT, /chat/room/1/activity, chat-command-route",
        "GET, /chat/rooms/me, chat-query-route",
        "GET, /chat/room/1, chat-query-route",
        "GET, /chat/room/1/me, chat-query-route",
        "GET, /chat/room/1/messages, chat-query-route",
        "GET, /chat/rooms/popular, chat-public-query-route",
        "GET, /chat/other, chat-route",
    )
    @DisplayName("요청의 Method와 Path에 맞는 Route가 선택된다")
    fun selectsRoute(method: String, path: String, expectedRouteId: String) {
        assertThat(firstMatchedRouteId(MockServerHttpRequest.method(HttpMethod.valueOf(method), path).build()))
            .isEqualTo(expectedRouteId)
    }

    @ParameterizedTest
    @CsvSource("websocket", "WebSocket")
    @DisplayName("SockJS 경로는 Upgrade 헤더가 있을 때만 WebSocket Route로 간다")
    fun selectsWebsocketUpgradeRoute(upgrade: String) {
        val request = MockServerHttpRequest.get("/ws-sockjs/1/a/websocket").header("Upgrade", upgrade).build()

        assertThat(firstMatchedRouteId(request)).isEqualTo("ws-upgrade")
    }

    private fun firstMatchedRouteId(request: MockServerHttpRequest): String? =
        Flux.fromIterable(routeLocators)
            .concatMap { it.routes }
            .filterWhen { route -> Mono.from(route.predicate.apply(MockServerWebExchange.from(request))) }
            .next()
            .map { it.id }
            .block()
}
