package org.example.oauth2.authorizationserver.token.adapter.out.redis

import org.example.common.enums.RedisKey
import org.example.oauth2.authorizationserver.token.application.port.out.AuthorizedClientPort
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.core.script.RedisScript
import org.springframework.stereotype.Repository

@Repository
class RedisAuthorizedClientAdapter(
    private val redisAccessTokenAdapter: RedisAccessTokenAdapter,
    private val redisRefreshTokenAdapter: RedisRefreshTokenAdapter,
    private val stringRedisTemplate: StringRedisTemplate,
    @Qualifier("storeTokens_lua") private val storeTokensLua: RedisScript<Boolean>,
    @Qualifier("deleteTokens_lua") private val deleteTokensLua: RedisScript<Boolean>,
) : AuthorizedClientPort {

    override fun save(
        clientRegistrationId: String,
        email: String,
        accessToken: String,
        refreshToken: String,
        claims: Map<String, String>,
    ): Boolean {
        val accessTokenKey = RedisKey.ACCESS_TOKEN.keyFor(clientRegistrationId, email)
        if (redisAccessTokenAdapter.existsByTokenKey(accessTokenKey)) {
            remove(email)
        }

        val keys = listOf(
            RedisKey.ACCESS_CLAIMS.keyFor(accessToken),
            accessTokenKey,
            RedisKey.REFRESH_TOKEN.keyFor(clientRegistrationId, refreshToken),
            RedisKey.REFRESH_TOKEN.keyFor(clientRegistrationId, email),
            RedisKey.TOKENS_SET.keyFor(email),
        )

        val claimsFlat = redisAccessTokenAdapter.getClaimFlattenMap(claims)
        val args = buildList {
            add(redisAccessTokenAdapter.getTTL().seconds.toString())
            add(redisRefreshTokenAdapter.getTTL().seconds.toString())
            add((claimsFlat.size / 2).toString())
            addAll(claimsFlat)
            add(accessToken)
            add(refreshToken)
            add(email)
        }

        stringRedisTemplate.execute(storeTokensLua, keys, *args.toTypedArray())
        return true
    }

    override fun remove(email: String): Boolean {
        stringRedisTemplate.execute(deleteTokensLua, listOf(RedisKey.TOKENS_SET.keyFor(email)))
        return true
    }
}
