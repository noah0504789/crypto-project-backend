package org.example.apigateway.endpoint

import org.assertj.core.api.Assertions.assertThat
import org.example.apigateway.config.ReactiveSecurityConfig
import org.example.apigateway.config.TestDownstreamServerConfig
import org.example.apigateway.config.TestGatewayCorsConfig
import org.example.apigateway.config.TestGatewayJwtConfig
import org.example.apigateway.config.TestGatewayRouteConfig
import org.example.apigateway.config.TestLoadBalancerConfig
import org.example.apigateway.config.TestPropertiesConfig
import org.example.apigateway.config.TestWebFluxObjectMapperConfig
import org.example.common.test.config.TestBootApplication
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.autoconfigure.EnableAutoConfiguration
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.HttpMethod
import org.springframework.test.web.reactive.server.WebTestClient

@SpringBootTest(
    classes = [
        TestBootApplication::class,
        ReactiveSecurityConfig::class,
        TestWebFluxObjectMapperConfig::class,
        TestGatewayJwtConfig::class,
        TestGatewayCorsConfig::class,
        TestGatewayRouteConfig::class,
        TestPropertiesConfig::class,
        TestDownstreamServerConfig::class,
        TestLoadBalancerConfig::class,
    ],
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
)
@EnableAutoConfiguration
@AutoConfigureWebTestClient
class DefaultSecurityPolicyE2ETest(@Autowired private val webTestClient: WebTestClient) {

    @ParameterizedTest
    @CsvSource("GET, /unknown", "POST, /markets", "POST, /ws-native", "POST, /internal/other")
    @DisplayName("허용하지 않은 요청은 로그인한 사용자도 막는다")
    fun deniesUndeclaredRequests(method: String, path: String) {
        webTestClient.method(HttpMethod.valueOf(method)).uri(path).exchange().expectStatus().isUnauthorized
        webTestClient.method(HttpMethod.valueOf(method)).uri(path)
            .headers { it.setBearerAuth("user-token") }
            .exchange()
            .expectStatus().isForbidden
    }

    @ParameterizedTest
    @CsvSource("OPTIONS, /unknown", "POST, /internal/deployment/drain", "GET, /actuator/health", "GET, /chat/other")
    @DisplayName("공개로 정한 요청은 토큰 없이 통과한다")
    fun permitsPublicRequests(method: String, path: String) {
        webTestClient.method(HttpMethod.valueOf(method)).uri(path).exchange()
            .expectStatus().value { status -> assertThat(status).isNotIn(401, 403) }
    }

    @ParameterizedTest
    @CsvSource(
        "GET, /user/me/profile", "PATCH, /user/me/profile", "GET, /ws-native", "GET, /chat/rooms/me",
        "GET, /chat/room/1", "POST, /chat/room", "PUT, /chat/room/1/activity", "GET, /price-alerts/me", "GET, /notifications/me",
    )
    @DisplayName("로그인이 필요한 요청은 ROLE_USER 가 있으면 통과하고 없으면 막는다")
    fun requiresUserRole(method: String, path: String) {
        webTestClient.method(HttpMethod.valueOf(method)).uri(path)
            .headers { it.setBearerAuth("user-token") }
            .exchange()
            .expectStatus().value { status -> assertThat(status).isNotIn(401, 403) }
        webTestClient.method(HttpMethod.valueOf(method)).uri(path)
            .headers { it.setBearerAuth("no-role-token") }
            .exchange()
            .expectStatus().isForbidden
    }
}
