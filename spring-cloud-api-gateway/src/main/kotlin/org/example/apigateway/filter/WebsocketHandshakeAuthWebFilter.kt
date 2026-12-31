package org.example.apigateway.filter

import org.example.common.enums.AuthTokenKey
import org.example.common.enums.HttpHeaderKey
import org.example.common.enums.JwtClaimKey
import org.example.common.properties.ApiPathProperties
import org.springframework.core.annotation.Order
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.context.ReactiveSecurityContextHolder
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken
import org.springframework.stereotype.Component
import org.springframework.web.server.ServerWebExchange
import org.springframework.web.server.WebFilter
import org.springframework.web.server.WebFilterChain
import reactor.core.publisher.Mono

@Component
@Order(-1000)
class WebsocketHandshakeAuthWebFilter(
    private val jwtDecoder: ReactiveJwtDecoder,
    private val apiPathProperties: ApiPathProperties,
) : WebFilter {

    override fun filter(exchange: ServerWebExchange, chain: WebFilterChain): Mono<Void> {
        val request = exchange.request

        if (!isWebSocketPath(request.path.value()) || request.method == HttpMethod.OPTIONS) {
            return chain.filter(exchange)
        }

        val accessToken = request.queryParams.getFirst(AuthTokenKey.ACCESS_TOKEN_QUERY.value())
        if (accessToken.isNullOrBlank()) return unauthorized(exchange)

        return jwtDecoder.decode(accessToken)
            .flatMap { jwt -> authenticate(exchange, chain, jwt) }
            .onErrorResume { unauthorized(exchange) }
    }

    private fun isWebSocketPath(path: String): Boolean =
        isEndpointPath(path, apiPathProperties.websocket.sockJsEndpoint) ||
            isEndpointPath(path, apiPathProperties.websocket.nativeEndpoint)

    private fun isEndpointPath(path: String, endpoint: String): Boolean = path == endpoint || path.startsWith("$endpoint/")

    private fun authenticate(exchange: ServerWebExchange, chain: WebFilterChain, jwt: Jwt): Mono<Void> {
        val userId: String? = jwt.getClaimAsString(JwtClaimKey.USER_ID.value())
        if (userId.isNullOrBlank()) return unauthorized(exchange)

        val mutatedRequest = exchange.request.mutate()
            .headers { headers -> headers.set(HttpHeaderKey.USER_ID.value(), userId) }
            .build()
        val mutatedExchange = exchange.mutate().request(mutatedRequest).build()
        val authentication = JwtAuthenticationToken(jwt, resolveAuthorities(jwt), userId)

        return chain.filter(mutatedExchange)
            .contextWrite(ReactiveSecurityContextHolder.withAuthentication(authentication))
    }

    private fun resolveAuthorities(jwt: Jwt): List<SimpleGrantedAuthority> {
        val roles: List<String?> = jwt.getClaimAsStringList(JwtClaimKey.ROLES.value()) ?: return emptyList()

        return roles.filterNotNull()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .map { SimpleGrantedAuthority(it) }
    }

    private fun unauthorized(exchange: ServerWebExchange): Mono<Void> {
        exchange.response.setStatusCode(HttpStatus.UNAUTHORIZED)
        return exchange.response.setComplete()
    }
}
