package org.example.websocket.gateway.adapter.`in`.websocket.stomp.ratelimit

import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.core.script.RedisScript
import org.springframework.stereotype.Component

@Component
class RedisChatMessageRateLimiter(
    private val redisTemplate: StringRedisTemplate,
    private val properties: ChatMessageRateLimitProperties,
    @Qualifier("chatMessageRateLimit_lua") private val chatMessageRateLimitLua: RedisScript<Long>,
) {

    private val log = LoggerFactory.getLogger(javaClass)

    fun isAllowed(userId: String, roomId: String): Boolean {
        if (!properties.enabled) {
            return true
        }

        return try {
            consume(USER_KEY_PREFIX + userId, properties.user) && consume(ROOM_KEY_PREFIX + roomId, properties.room)
        } catch (e: RuntimeException) {
            log.error("[stomp-rate-limit] Redis error; chat message allowed by fail-open policy", e)
            true
        }
    }

    private fun consume(key: String, bucket: ChatMessageRateLimitProperties.Bucket): Boolean {
        val result: Long? = redisTemplate.execute(
            chatMessageRateLimitLua,
            listOf(key),
            bucket.replenishRate.toString(),
            bucket.burstCapacity.toString(),
        )

        return result == 1L
    }

    private companion object {
        const val USER_KEY_PREFIX = "rate-limit:stomp:chat-message:user:"
        const val ROOM_KEY_PREFIX = "rate-limit:stomp:chat-message:room:"
    }
}
