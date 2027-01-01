package org.example.oauth2.authorizationserver.token.adapter.out.redis

import org.example.common.enums.RedisKey
import org.example.common.properties.JwtProperties
import org.example.oauth2.authorizationserver.token.application.port.out.RefreshTokenPort
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.core.script.RedisScript
import org.springframework.stereotype.Repository
import java.time.Duration

@Repository
class RedisRefreshTokenAdapter(
    private val stringRedisTemplate: StringRedisTemplate,
    @Qualifier("storeRefreshToken_lua") private val storeRefreshTokenLua: RedisScript<Boolean>,
    private val jwtProperties: JwtProperties,
) : RefreshTokenPort {

    override fun cache(refreshToken: String, clientRegistrationId: String, email: String) {
        val keys = listOf(
            RedisKey.REFRESH_TOKEN.keyFor(clientRegistrationId, email),
            RedisKey.REFRESH_EMAIL_PREFIX.keyFor(clientRegistrationId),
            RedisKey.TOKENS_SET.keyFor(email),
        )

        stringRedisTemplate.execute(storeRefreshTokenLua, keys, getTTL().seconds.toString(), refreshToken, email)
    }

    fun getTTL(): Duration = Duration.ofMillis(jwtProperties.refreshTokenExpirationMs())

    override fun findValue(clientRegistrationId: String, username: String): String? =
        stringRedisTemplate.opsForValue().get(RedisKey.REFRESH_TOKEN.keyFor(clientRegistrationId, username))

    override fun findEmail(clientRegistrationId: String, token: String): String? =
        stringRedisTemplate.opsForValue().get(RedisKey.REFRESH_TOKEN.keyFor(clientRegistrationId, token))

    override fun existsByToken(clientRegistrationId: String, refreshToken: String): Boolean =
        stringRedisTemplate.hasKey(RedisKey.REFRESH_TOKEN.keyFor(clientRegistrationId, refreshToken))
}
