package org.example.oauth2.authorizationserver.token.adapter.out.redis

import org.example.common.enums.RedisKey
import org.example.common.properties.JwtProperties
import org.example.common.redis.operation.StringRedisHashOperations
import org.example.oauth2.authorizationserver.token.application.port.out.AccessTokenPort
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.stereotype.Repository
import java.time.Duration

@Repository
class RedisAccessTokenAdapter(
    private val hash: StringRedisHashOperations,
    private val stringRedisTemplate: StringRedisTemplate,
    private val jwtProperties: JwtProperties,
) : AccessTokenPort {

    fun getTTL(): Duration = Duration.ofMillis(jwtProperties.accessTokenExpirationMs())

    override fun findValue(clientRegistrationId: String, username: String): String? =
        stringRedisTemplate.opsForValue().get(RedisKey.ACCESS_TOKEN.keyFor(clientRegistrationId, username))

    override fun findClaims(accessToken: String): Map<String, String> =
        hash.find(RedisKey.ACCESS_CLAIMS.keyFor(accessToken))

    fun existsByTokenKey(tokenKey: String): Boolean = stringRedisTemplate.hasKey(tokenKey)

    override fun existsByToken(accessToken: String): Boolean =
        hash.hasEntries(RedisKey.ACCESS_CLAIMS.keyFor(accessToken))

    fun getClaimFlattenMap(claims: Map<String, String>): List<String> =
        claims.flatMap { (name, value) -> listOf(name, value) }
}
