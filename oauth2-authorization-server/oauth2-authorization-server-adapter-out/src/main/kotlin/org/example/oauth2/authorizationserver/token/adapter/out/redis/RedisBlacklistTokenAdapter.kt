package org.example.oauth2.authorizationserver.token.adapter.out.redis

import jakarta.annotation.PostConstruct
import org.example.common.enums.RedisKey
import org.example.oauth2.authorizationserver.infra.redis.RedisSetRegistry
import org.example.oauth2.authorizationserver.token.application.port.out.BlacklistTokenPort
import org.springframework.data.redis.support.collections.RedisSet
import org.springframework.stereotype.Repository

@Repository
class RedisBlacklistTokenAdapter(private val registry: RedisSetRegistry) : BlacklistTokenPort {

    private lateinit var blacklistTokenCache: RedisSet<String>

    @PostConstruct
    fun init() {
        blacklistTokenCache = registry.getSet(RedisKey.BLACKLIST_TOKEN_SET.keyFor())
    }

    override fun register(accessToken: String) {
        blacklistTokenCache.add(accessToken)
    }

    override fun existsByAccessToken(accessToken: String): Boolean = blacklistTokenCache.contains(accessToken)
}
