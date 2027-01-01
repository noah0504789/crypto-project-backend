package org.example.chat.chatroom.application.service

import org.example.chat.chatroom.application.port.`in`.PopularChatRoomRefreshUseCase
import org.example.chat.chatroom.application.port.out.ChatRoomCachePort
import org.example.chat.chatroom.application.port.out.ChatRoomPersistencePort
import org.example.chat.chatroom.application.properties.PopularChatRoomProperties
import org.example.chat.chatroom.domain.model.ChatRoom
import org.example.chat.chatroom.domain.model.ChatRoomCategory
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import kotlin.math.roundToLong

/**
 * 인기방 인기도를 주기적으로 재계산한다(스케줄러가 호출). 메시지 저장 시 실시간 갱신을 하지 않고,
 * category별로 방 전체를 스캔해 [ChatRoom.popularity] 산식으로 popularity를 계산한 뒤:
 * - Mongo 각 방의 `popularity` 필드를 bulk 갱신(인기방 정렬/커서 소스)
 * - 상위 `chat.popular-room.index-size`개로 Redis 인기방 zset을 통째 재구축
 *
 * 실행 간 값은 다소 stale하며, 그 사이 캐시 미스는 on-read 복구(`ChatRoomQueryRepairService`)가 처리한다.
 * 전체 스캔은 산식이 msgCnt 외 항으로 갈라져도 정확한 top-N을 보장하기 위한 선택이다(방 수 유한 전제).
 */
@Service
class PopularChatRoomRefreshService(
    private val popularChatRoomProperties: PopularChatRoomProperties,
    private val persistence: ChatRoomPersistencePort,
    private val cache: ChatRoomCachePort,
) : PopularChatRoomRefreshUseCase {

    private val log = LoggerFactory.getLogger(javaClass)

    override fun refresh() {
        ChatRoomCategory.entries.forEach { category ->
            try {
                refreshCategory(category)
            } catch (e: RuntimeException) {
                log.warn("[popularity] rebuild failed. category={}", category, e)
            }
        }
    }

    override fun rebuildIndex(category: ChatRoomCategory): List<ChatRoom> {
        val topRooms = persistence.listPopularRooms(category, popularChatRoomProperties.indexSize)
        cache.rebuildPopularIndex(category, topRooms)

        return topRooms
    }

    private fun refreshCategory(category: ChatRoomCategory) {
        val rooms = persistence.listRoomsForPopularityRecompute(category)
        if (rooms.isEmpty()) {
            cache.rebuildPopularIndex(category, emptyList())
            return
        }

        persistence.updatePopularities(rooms.associate { it.id!! to it.popularity().roundToLong() })

        val topRooms = rooms
            .sortedWith(compareByDescending<ChatRoom> { it.popularity().roundToLong() }.thenByDescending { it.id })
            .take(popularChatRoomProperties.indexSize)
        cache.rebuildPopularIndex(category, topRooms)
    }
}
