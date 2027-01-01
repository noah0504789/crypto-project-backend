package org.example.chat.chatmessage.application.service

import org.example.chat.cache.application.port.out.CacheRepairPort
import org.example.chat.chatmessage.application.port.out.ChatMessageCachePort
import org.example.chat.chatmessage.application.port.out.ChatMessagePersistencePort
import org.example.chat.chatmessage.application.service.query.ListChatMessagesQuery
import org.example.chat.chatmessage.domain.model.ChatMessage
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

@Service
class ChatMessageQueryRepairService(
    private val cache: ChatMessageCachePort,
    private val persistence: ChatMessagePersistencePort,
    private val cacheRepair: CacheRepairPort,
) {

    private val log = LoggerFactory.getLogger(javaClass)

    fun repairLatest(roomId: String, limit: Int): List<ChatMessage> =
        cacheRepair.repair("chatmessage:listLatest:$roomId:$limit") {
            repairCachedMessages(roomId, limit, cache.listLatestMessages(roomId, limit)) {
                persistence.listLatestMessages(roomId, limit)
            }
        }

    fun repairPrev(query: ListChatMessagesQuery): List<ChatMessage> {
        val roomId = query.roomId
        val lastMsgId = query.lastMsgId!!
        val lastCreatedAtMs = query.cursorCreatedAtMs()
        val limit = query.limit

        return cacheRepair.repair("chatmessage:listPrev:$roomId:$lastMsgId:$lastCreatedAtMs:$limit") {
            repairCachedMessages(roomId, limit, cache.listMessagesBefore(roomId, lastMsgId, lastCreatedAtMs, limit)) {
                persistence.listMessagesBefore(roomId, lastMsgId, lastCreatedAtMs, limit)
            }
        }
    }

    private fun repairCachedMessages(
        roomId: String,
        limit: Int,
        cached: List<ChatMessage>,
        loadStored: () -> List<ChatMessage>,
    ): List<ChatMessage> {
        if (cached.size >= limit) {
            return cached
        }

        val stored = loadStored()
        if (stored.isNotEmpty()) {
            warmUpListSafely(stored, roomId)
        }

        return if (cached.isEmpty()) stored else merge(cached, stored, limit)
    }

    // 방금 보낸 메시지는 본문이 저장되기 전까지 캐시에만 있어 MongoDB 결과로 바꾸지 않고 합친다.
    private fun merge(cached: List<ChatMessage>, stored: List<ChatMessage>, limit: Int): List<ChatMessage> =
        (stored + cached).associateBy { it.id }.values
            .sortedWith(LATEST_FIRST)
            .take(limit)

    private fun warmUpListSafely(messages: List<ChatMessage>, roomId: String) {
        try {
            cache.warmUpList(messages, roomId)
        } catch (e: RuntimeException) {
            log.warn("[cache] chatmessage warmUpList failed. roomId={}, size={}", roomId, messages.size, e)
        }
    }

    private companion object {

        val LATEST_FIRST: Comparator<ChatMessage> =
            compareByDescending<ChatMessage> { it.createdAtEpochMillis() }.thenByDescending { it.id }
    }
}
