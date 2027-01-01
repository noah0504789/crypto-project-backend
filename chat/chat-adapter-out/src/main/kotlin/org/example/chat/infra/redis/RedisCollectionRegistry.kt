package org.example.chat.infra.redis

import com.github.benmanes.caffeine.cache.Cache
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.data.redis.core.RedisTemplate
import org.springframework.data.redis.support.collections.DefaultRedisSet
import org.springframework.data.redis.support.collections.DefaultRedisZSet
import org.springframework.data.redis.support.collections.RedisCollection
import org.springframework.data.redis.support.collections.RedisSet
import org.springframework.data.redis.support.collections.RedisZSet
import org.springframework.stereotype.Component

@Component
class RedisCollectionRegistry(
    @Qualifier("masterHashRedisTemplate") private val masterRedisTemplate: RedisTemplate<String, String>,
    @Qualifier("replicaHashRedisTemplate") private val replicaRedisTemplate: RedisTemplate<String, String>,
    private val cache: Cache<String, RedisCollection<String>>,
) {

    fun getMasterSet(key: String): RedisSet<String> =
        cache.get("set:$key") { DefaultRedisSet(key, masterRedisTemplate) } as RedisSet<String>

    fun getMasterZSet(key: String): RedisZSet<String> =
        cache.get("zset:$key") { DefaultRedisZSet(key, masterRedisTemplate) } as RedisZSet<String>

    fun getReplicaZSet(key: String): RedisZSet<String> =
        cache.get("zset:$key") { DefaultRedisZSet(key, replicaRedisTemplate) } as RedisZSet<String>
}
