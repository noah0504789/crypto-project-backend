package org.example.websocket.gateway.session.adapter.out.redis

import org.example.common.enums.RedisKey.SESSION_INFO
import org.example.common.redis.operation.StringRedisHashOperations
import org.example.websocket.gateway.session.adapter.out.properties.SessionProperties
import org.example.websocket.gateway.session.application.out.SessionLocationPort
import org.springframework.data.redis.core.RedisTemplate
import org.springframework.stereotype.Component

@Component
class RedisSessionLocationAdapter(
    private val hash: StringRedisHashOperations,
    private val redisTemplate: RedisTemplate<String, String>,
    private val sessionProperties: SessionProperties,
) : SessionLocationPort {

    override fun save(userId: String, sessionId: String, serverId: String) {
        hash.update(SESSION_INFO.keyFor(userId), sessionId, serverId)
        refreshTtl(userId)
    }

    override fun deleteIfServerMatches(userId: String, sessionId: String, expectedServerId: String) {
        val curServerId: String? = hash.findField(SESSION_INFO.keyFor(userId), sessionId)
        if (curServerId != expectedServerId) return

        delete(userId, sessionId)
    }

    override fun delete(userId: String, sessionId: String) {
        val sessionInfoKey = SESSION_INFO.keyFor(userId)
        hash.deleteField(sessionInfoKey, sessionId)

        val size: Long? = hash.size(sessionInfoKey)
        if (size == 0L) redisTemplate.delete(sessionInfoKey)
    }

    override fun refreshTtl(userId: String) {
        redisTemplate.expire(SESSION_INFO.keyFor(userId), sessionProperties.ttl)
    }
}
