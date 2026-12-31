package org.example.apigateway.ratelimit

import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver

@JvmRecord
data class GatewayKeyResolvers(
    val ip: KeyResolver,
    val user: KeyResolver,
    val userOrIp: KeyResolver,
)
