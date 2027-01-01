package org.example.oauth2.authorizationserver.infra.redis

import com.github.benmanes.caffeine.cache.Cache
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.support.collections.DefaultRedisSet
import org.springframework.data.redis.support.collections.RedisSet
import org.springframework.stereotype.Component

@Component
class RedisSetRegistry(
    private val stringRedisTemplate: StringRedisTemplate,
    private val cache: Cache<String, RedisSet<String>>,
) {

    fun getSet(key: String): RedisSet<String> = cache.get(key) { DefaultRedisSet(it, stringRedisTemplate) }
}
