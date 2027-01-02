package org.example.chat.chatroom.application.service

import org.example.chat.cache.application.exception.ChatCacheRepairUnavailableException
import org.example.chat.cache.application.port.out.CacheRepairPort
import org.example.chat.chatroom.application.exception.ChatRoomNotFoundException
import org.example.chat.chatroom.application.port.`in`.PopularChatRoomRefreshUseCase
import org.example.chat.chatroom.application.port.out.ChatRoomCachePort
import org.example.chat.chatroom.application.port.out.ChatRoomPersistencePort
import org.example.chat.chatroom.application.properties.MyChatRoomProperties
import org.example.chat.chatroom.application.properties.PopularChatRoomProperties
import org.example.chat.chatroom.application.service.query.ListMyChatRoomsQuery
import org.example.chat.chatroom.application.service.query.ListPopularChatRoomsQuery
import org.example.chat.chatroom.application.service.result.ChatRoomCacheLookupResult
import org.example.chat.chatroom.application.service.result.MyChatRoomState
import org.example.chat.chatroom.domain.model.ChatRoom
import org.example.chat.chatroom.domain.model.ChatRoomCategory
import org.example.chat.chatroom.domain.service.MyChatRoomScoreCalculator
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

@Service
class ChatRoomQueryRepairService(
    private val cache: ChatRoomCachePort,
    private val persistence: ChatRoomPersistencePort,
    private val myChatRoomProperties: MyChatRoomProperties,
    private val cacheRepair: CacheRepairPort,
    private val popularChatRoomRefresh: PopularChatRoomRefreshUseCase,
    private val popularChatRoomProperties: PopularChatRoomProperties,
) {

    private val log = LoggerFactory.getLogger(javaClass)

    fun repairRoom(roomId: String): ChatRoom =
        cacheRepair.repair("chatroom:findById:$roomId") {
            cache.findById(roomId).orElseGet { loadRoomAndWarmUp(roomId) }
        }

    fun repairRoomsByIds(roomIds: List<String>?): List<ChatRoom> =
        roomIds.orEmpty().mapNotNull { repairRoomSafely(it) }

    fun repairPopularRooms(category: ChatRoomCategory, limit: Int): List<ChatRoom> =
        cacheRepair.repair("chatroom:listMostPopular:${category.name}:$limit") {
            repairCachedRooms(cache.listPopularRooms(category, limit), limit) {
                loadPopularRoomsAndWarmUp(category, limit)
            }
        }

    fun repairPopularRoomsAfter(query: ListPopularChatRoomsQuery): List<ChatRoom> {
        val category = query.category
        val lastRoomId = query.lastRoomId!!
        val lastPopularity = query.lastPopularity!!
        val limit = query.limit

        return cacheRepair.repair("chatroom:listNextPopular:${category.name}:$lastRoomId:$lastPopularity:$limit") {
            repairCachedRooms(cache.listPopularRoomsAfter(category, lastRoomId, lastPopularity, limit), limit) {
                warmUpAndReturn(persistence.listPopularRoomsAfter(category, lastRoomId, lastPopularity, limit))
            }
        }
    }

    fun repairMyRooms(memberId: String, limit: Int): List<ChatRoom> =
        cacheRepair.repair("chatroom:listLatestActive:$memberId:$limit") {
            repairCachedRooms(cache.listLatestActiveRooms(memberId, limit), limit) {
                rebuildMyRoomIndexAndPage(memberId, null, null, limit)
            }
        }

    fun repairMyRoomsBefore(query: ListMyChatRoomsQuery, score: Long): List<ChatRoom> {
        val memberId = query.memberId
        val lastRoomId = query.lastMsgId!!
        val limit = query.limit

        return cacheRepair.repair("chatroom:listActiveBefore:$memberId:$lastRoomId:$score:$limit") {
            repairCachedRooms(cache.listActiveRoomsBefore(memberId, lastRoomId, score, limit), limit) {
                rebuildMyRoomIndexAndPage(memberId, lastRoomId, score, limit)
            }
        }
    }

    private fun repairCachedRooms(
        cached: ChatRoomCacheLookupResult,
        limit: Int,
        loadWithoutIndex: () -> List<ChatRoom>,
    ): List<ChatRoom> {
        if (cached.hasNoIndex()) {
            return loadWithoutIndex()
        }
        if (cached.isAllHit()) {
            return cached.hits
        }

        return cached.mergeWith(loadRoomsAndWarmUp(cached.misses), limit)
    }

    private fun loadRoomAndWarmUp(roomId: String): ChatRoom {
        val stored = persistence.findByIdWithLatestMessage(roomId).orElseThrow { ChatRoomNotFoundException(roomId) }
        warmUpSafely(stored)

        return stored
    }

    /** 바깥 목록 repair 가 이미 락을 쥐고 있으므로 빠진 방마다 2단 repair 를 다시 타지 않고 한 번에 읽는다. */
    private fun loadRoomsAndWarmUp(roomIds: List<String>): List<ChatRoom> =
        warmUpAndReturn(persistence.listByIdsWithLatestMessage(roomIds))

    // 목록이 없으면 이번 페이지만 채우지 않고 상위 N개로 목록을 통째로 만든다. 그러지 않으면 다음 재계산까지 매번 MongoDB 로 간다.
    private fun loadPopularRoomsAndWarmUp(category: ChatRoomCategory, limit: Int): List<ChatRoom> {
        if (limit > popularChatRoomProperties.indexSize) {
            return warmUpAndReturn(persistence.listPopularRooms(category, limit))
        }

        return warmUpAndReturn(popularChatRoomRefresh.rebuildIndex(category).take(limit))
    }

    /**
     * 내 방 정렬 인덱스가 통째로 비었을 때 Mongo(durable source)로 다시 만든다.
     *
     * 정렬 키 `(unread, lastMsgCreatedAt, roomId)` 는 방 쪽 사실과 사용자 읽음 위치가
     * 섞여 있어 Mongo 인덱스 하나로는 정렬할 수 없다. 그래서 사용자의 membership 전체와 방을
     * batch로 읽어 여기서 계산·정렬하고, 상위 `chat.my-room.rebuild-limit`개를 Redis
     * 인덱스에 통째로 심은 뒤 요청한 페이지만 잘라 돌려준다.
     */
    private fun rebuildMyRoomIndexAndPage(
        memberId: String,
        cursorRoomId: String?,
        cursorScore: Long?,
        limit: Int,
    ): List<ChatRoom> {
        val scoredRooms = scoreMyRooms(memberId)
        if (scoredRooms.isEmpty()) {
            return emptyList()
        }

        warmUpListSafely(scoredRooms.map { it.room })
        rebuildActiveIndexSafely(memberId, scoredRooms)

        return scoredRooms
            .filter { it.isBefore(cursorScore, cursorRoomId) }
            .take(limit)
            .map { it.room }
    }

    private fun scoreMyRooms(memberId: String): List<ScoredChatRoom> =
        persistence.listMyRoomStates(memberId)
            .map { ScoredChatRoom.from(it) }
            .sortedWith(compareByDescending<ScoredChatRoom> { it.score }.thenByDescending { it.roomId })
            .take(myChatRoomProperties.rebuildLimit)

    private fun rebuildActiveIndexSafely(memberId: String, scoredRooms: List<ScoredChatRoom>) {
        try {
            cache.rebuildActiveIndex(memberId, scoredRooms.associate { it.roomId to it.score })
        } catch (e: RuntimeException) {
            log.warn(
                "[projection] my chatroom index rebuild failed. memberId={}, size={}",
                memberId, scoredRooms.size, e,
            )
        }
    }

    private fun warmUpAndReturn(rooms: List<ChatRoom>): List<ChatRoom> {
        warmUpListSafely(rooms)

        return rooms
    }

    /** 방 하나를 못 채우면 목록에서 빼되, 일시 장애는 일부가 빠진 목록을 성공으로 내보내지 않도록 위로 올린다. */
    private fun repairRoomSafely(roomId: String): ChatRoom? =
        try {
            repairRoom(roomId)
        } catch (e: ChatCacheRepairUnavailableException) {
            throw e
        } catch (e: RuntimeException) {
            log.warn("[chatroom cache partial repair skipped] roomId={}, reason={}", roomId, e.message)
            null
        }

    private fun warmUpSafely(room: ChatRoom) {
        try {
            cache.warmUp(room)
        } catch (e: RuntimeException) {
            log.warn("[cache] chatroom warmUp failed. roomId={}", room.id, e)
        }
    }

    private fun warmUpListSafely(rooms: List<ChatRoom>) {
        if (rooms.isEmpty()) {
            return
        }

        try {
            cache.warmUpList(rooms)
        } catch (e: RuntimeException) {
            log.warn("[cache] chatroom warmUpList failed. size={}", rooms.size, e)
        }
    }

    /** 방과 그 사용자의 정렬 점수. 점수 규칙은 [MyChatRoomScoreCalculator] 한 곳에서만 온다. */
    private data class ScoredChatRoom(val room: ChatRoom, val score: Long) {

        val roomId: String
            get() = room.id!!

        fun isBefore(cursorScore: Long?, cursorRoomId: String?): Boolean = when {
            cursorScore == null -> true
            score != cursorScore -> score < cursorScore
            else -> cursorRoomId != null && roomId < cursorRoomId
        }

        companion object {

            fun from(state: MyChatRoomState): ScoredChatRoom {
                val room = state.room
                val lastMsgCreatedAtMs = room.lastMsgCreatedAtMs()
                val score = if (room.hasUnread(state.lastMsgReadSeq)) {
                    MyChatRoomScoreCalculator.unread(lastMsgCreatedAtMs)
                } else {
                    MyChatRoomScoreCalculator.read(lastMsgCreatedAtMs)
                }

                return ScoredChatRoom(room, score)
            }
        }
    }
}
