package org.example.apigateway.ratelimit

import org.example.common.enums.JwtClaimKey
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver
import org.springframework.cloud.gateway.filter.ratelimit.RedisRateLimiter
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken
import reactor.core.publisher.Mono
import java.net.InetSocketAddress
import java.security.Principal

@Configuration
class RateLimitConfig {

    @Bean
    fun gatewayKeyResolvers(): GatewayKeyResolvers {
        val ip = KeyResolver { exchange ->
            Mono.justOrEmpty<InetSocketAddress>(exchange.request.remoteAddress)
                .map { it.address }
                .map { address -> "ip:${address.hostAddress}" }
        }

        val user = KeyResolver { exchange ->
            exchange.getPrincipal<Principal>()
                .ofType(JwtAuthenticationToken::class.java)
                .filter { it.isAuthenticated }
                .map { it.token.getClaimAsString(JwtClaimKey.USER_ID.value()) }
                .filter { it.isNotBlank() }
                .map { userId -> "user:$userId" }
        }

        val userOrIp = KeyResolver { exchange -> user.resolve(exchange).switchIfEmpty(ip.resolve(exchange)) }

        return GatewayKeyResolvers(ip, user, userOrIp)
    }

    @Bean
    fun gatewayRedisRateLimiter(properties: GatewayRateLimitProperties): RedisRateLimiter {
        val defaultBucket = properties.publicQuery
        val rateLimiter = RedisRateLimiter(
            defaultBucket.replenishRate,
            defaultBucket.burstCapacity,
            defaultBucket.requestedTokens,
        )

        mapOf(
            RateLimitedRouteId.OAUTH2_AUTHORIZATION to properties.oauth2Authorization,
            RateLimitedRouteId.OAUTH2_CALLBACK to properties.oauth2Callback,
            RateLimitedRouteId.TOKEN_REFRESH to properties.tokenRefresh,
            RateLimitedRouteId.LOGOUT to properties.logout,
            RateLimitedRouteId.USER_SIGN_UP to properties.signUp,
            RateLimitedRouteId.USER_COMMAND to properties.command,
            RateLimitedRouteId.USER_QUERY to properties.query,
            RateLimitedRouteId.WEBSOCKET_NATIVE_HANDSHAKE to properties.websocketHandshake,
            RateLimitedRouteId.WEBSOCKET_HANDSHAKE to properties.websocketHandshake,
            RateLimitedRouteId.CHAT_COMMAND to properties.command,
            RateLimitedRouteId.CHAT_QUERY to properties.query,
            RateLimitedRouteId.CHAT_PUBLIC_QUERY to properties.publicQuery,
            RateLimitedRouteId.MARKET_COMMAND to properties.command,
            RateLimitedRouteId.MARKET_QUERY to properties.query,
            RateLimitedRouteId.MARKET_PUBLIC_QUERY to properties.publicQuery,
            RateLimitedRouteId.NOTIFICATION_COMMAND to properties.command,
            RateLimitedRouteId.NOTIFICATION_QUERY to properties.query,
        ).forEach { (routeId, bucket) -> rateLimiter.config[routeId] = toConfig(bucket) }

        return rateLimiter
    }

    private fun toConfig(bucket: GatewayRateLimitProperties.Bucket): RedisRateLimiter.Config =
        RedisRateLimiter.Config()
            .setReplenishRate(bucket.replenishRate)
            .setBurstCapacity(bucket.burstCapacity)
            .setRequestedTokens(bucket.requestedTokens)
}
