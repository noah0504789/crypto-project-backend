package org.example.chat.chatmessage.adapter.out.scheduler

import org.example.chat.exception.ChatCacheException
import org.example.chat.infra.properties.ChatCacheProperties
import org.example.common.enums.RedisKey.CHAT_MESSAGE_ACCESS_BY_ROOM_INDEX
import org.example.common.enums.RedisKey.CHAT_MESSAGE_BODY
import org.example.common.enums.RedisKey.CHAT_MESSAGE_ORDER
import org.example.common.time.Clock
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.data.redis.core.RedisTemplate
import org.springframework.data.redis.core.ScanOptions
import org.springframework.data.redis.core.script.RedisScript
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

@Component
class ChatMessageScheduler(
    private val redisTemplate: RedisTemplate<String, String>,
    private val clockService: Clock,
    private val chatCacheProperties: ChatCacheProperties,
    @Qualifier("removeExpiredChatMessages_lua") private val removeExpiredChatMessagesLua: RedisScript<Long>,
) {

    @Scheduled(cron = "\${chat.scheduler.message-cleanup.cron}")
    fun removeExpiringMessages() {
        val cutoff = clockService.now().toEpochMilli() - chatCacheProperties.messageRetention.toMillis()

        // 접근 기록이 없는 방도 정리하려고 접근 기록 키가 아니라 순서 키를 훑는다.
        val options = ScanOptions.scanOptions()
            .match(CHAT_MESSAGE_ORDER.keyFor("*"))
            .count(100)
            .build()
        try {
            redisTemplate.scan(options).use { cursor ->
                cursor.forEach { removeExpiredMessages(CHAT_MESSAGE_ORDER.extractIdentifier(it), cutoff) }
            }
        } catch (e: Exception) {
            throw ChatCacheException("Failed to remove expiring messages from cache", e)
        }
    }

    private fun removeExpiredMessages(roomId: String, cutoff: Long) {
        val keys = listOf(
            CHAT_MESSAGE_ORDER.keyFor(roomId),
            CHAT_MESSAGE_BODY.keyFor(roomId),
            CHAT_MESSAGE_ACCESS_BY_ROOM_INDEX.keyFor(roomId),
        )

        do {
            val removed: Long? = redisTemplate.execute(
                removeExpiredChatMessagesLua,
                keys,
                cutoff.toString(),
                CLEANUP_BATCH_SIZE.toString(),
            )
        } while (removed == CLEANUP_BATCH_SIZE)
    }

    private companion object {

        // 메시지가 많은 방 하나가 Redis 를 오래 붙잡지 않게 나눠 지운다.
        const val CLEANUP_BATCH_SIZE = 500L
    }
}
