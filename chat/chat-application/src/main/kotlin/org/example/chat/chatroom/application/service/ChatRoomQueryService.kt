package org.example.chat.chatroom.application.service

import org.example.chat.chatroom.application.port.`in`.ChatRoomQueryUseCase
import org.example.chat.chatroom.application.port.out.ChatRoomCachePort
import org.example.chat.chatroom.application.port.out.ChatRoomPersistencePort
import org.example.chat.chatroom.application.service.query.GetMyChatRoomQuery
import org.example.chat.chatroom.application.service.query.ListMyChatRoomsQuery
import org.example.chat.chatroom.application.service.query.ListPopularChatRoomsQuery
import org.example.chat.chatroom.application.service.result.ChatRoomCacheLookupResult
import org.example.chat.chatroom.application.service.result.MyChatRoomSummary
import org.example.chat.chatroom.domain.model.ChatRoom
import org.example.chat.chatroom.domain.service.MyChatRoomScoreCalculator
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

@Service
class ChatRoomQueryService(
    private val cache: ChatRoomCachePort,
    private val persistence: ChatRoomPersistencePort,
    private val queryRepairService: ChatRoomQueryRepairService,
) : ChatRoomQueryUseCase {

    private val log = LoggerFactory.getLogger(javaClass)

    override fun getRoom(roomId: String): ChatRoom =
        cache.findById(roomId).orElseGet { queryRepairService.repairRoom(roomId) }

    override fun getMyRoom(query: GetMyChatRoomQuery): MyChatRoomSummary =
        cache.findById(query.roomId)
            .map { toSummaryWithLastRead(it, query.memberId) }
            .orElseGet {
                toSummaryWithPersistedLastRead(queryRepairService.repairRoom(query.roomId), query.memberId)
            }

    override fun listPopularRooms(query: ListPopularChatRoomsQuery): List<ChatRoom> {
        val limit = query.limit
        if (query.hasNoCursor()) {
            return resolveRooms(cache.listPopularRooms(query.category, limit), limit) {
                queryRepairService.repairPopularRooms(query.category, limit)
            }
        }

        val cached = cache.listPopularRoomsAfter(query.category, query.lastRoomId!!, query.lastPopularity!!, limit)
        return resolveRooms(cached, limit) { queryRepairService.repairPopularRoomsAfter(query) }
    }

    override fun listMyRooms(query: ListMyChatRoomsQuery): List<MyChatRoomSummary> {
        if (query.hasNoCursor()) {
            return resolveMyRooms(cache.listLatestActiveRooms(query.memberId, query.limit), query) {
                queryRepairService.repairMyRooms(query.memberId, query.limit)
            }
        }

        val score = calculateCursorScore(query)
        val cached = cache.listActiveRoomsBefore(query.memberId, query.lastMsgId!!, score, query.limit)
        return resolveMyRooms(cached, query) { queryRepairService.repairMyRoomsBefore(query, score) }
    }

    override fun existsByTitle(title: String): Boolean = persistence.existsByTitle(title)

    private fun resolveRooms(
        cached: ChatRoomCacheLookupResult,
        limit: Int,
        repairWithoutIndex: () -> List<ChatRoom>,
    ): List<ChatRoom> {
        if (cached.hasNoIndex()) {
            return repairWithoutIndex()
        }
        if (cached.isAllHit()) {
            return cached.hits
        }

        return cached.mergeWith(queryRepairService.repairRoomsByIds(cached.misses), limit)
    }

    private fun resolveMyRooms(
        cached: ChatRoomCacheLookupResult,
        query: ListMyChatRoomsQuery,
        repairWithoutIndex: () -> List<ChatRoom>,
    ): List<MyChatRoomSummary> {
        val memberId = query.memberId
        if (cached.hasNoIndex()) {
            return repairWithoutIndex().map { toSummaryWithPersistedLastRead(it, memberId) }
        }
        if (cached.isAllHit()) {
            return cached.hits.map { toSummaryWithLastRead(it, memberId) }
        }

        val repaired = queryRepairService.repairRoomsByIds(cached.misses)
        val hitSummaries = cached.hits.map { toSummaryWithLastRead(it, memberId) }
        val repairedSummaries = repaired.map { toSummaryWithPersistedLastRead(it, memberId) }
        val summariesById = (repairedSummaries + hitSummaries).associateBy { it.id }

        return cached.orderedIds.mapNotNull { summariesById[it] }.take(query.limit)
    }

    private fun toSummaryWithLastRead(room: ChatRoom, memberId: String): MyChatRoomSummary {
        val cachedSeq = cache.getLastReadSeq(room.id, memberId).orElse(null)
            ?: return toSummaryWithPersistedLastRead(room, memberId)

        return MyChatRoomSummary.fromRoom(room, cachedSeq)
    }

    private fun toSummaryWithPersistedLastRead(room: ChatRoom, memberId: String): MyChatRoomSummary {
        val lastReadSeq = persistence.getLastReadSeq(room.id, memberId)
        refreshActiveCacheSafely(room, memberId, lastReadSeq)

        return MyChatRoomSummary.fromRoom(room, lastReadSeq)
    }

    private fun refreshActiveCacheSafely(room: ChatRoom, memberId: String, lastReadSeq: Long?) {
        try {
            val roomId = room.id!!
            cache.updateLastReadSeq(roomId, memberId, lastReadSeq)

            val score = if (room.hasUnread(lastReadSeq)) {
                MyChatRoomScoreCalculator.unread(room.lastMsgCreatedAtMs())
            } else {
                MyChatRoomScoreCalculator.read(room.lastMsgCreatedAtMs())
            }
            cache.updateActivityScore(roomId, memberId, score)
        } catch (e: RuntimeException) {
            log.warn(
                "[cache] chatroom active cache refresh failed. roomId={}, memberId={}, lastReadSeq={}",
                room.id, memberId, lastReadSeq, e,
            )
        }
    }

    private fun calculateCursorScore(query: ListMyChatRoomsQuery): Long =
        if (query.cursorUnread()) {
            MyChatRoomScoreCalculator.unread(query.cursorLastMsgCreatedAt())
        } else {
            MyChatRoomScoreCalculator.read(query.cursorLastMsgCreatedAt())
        }
}
