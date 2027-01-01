package org.example.chat.chatroom.application.port.out

import org.example.chat.chatroom.application.service.result.ChatRoomCacheLookupResult
import org.example.chat.chatroom.domain.model.ChatRoom
import org.example.chat.chatroom.domain.model.ChatRoomCategory
import java.util.Optional

interface ChatRoomCachePort {

    fun warmUp(room: ChatRoom)

    fun warmUpList(rooms: List<ChatRoom>)

    fun rebuildPopularIndex(category: ChatRoomCategory, rooms: List<ChatRoom>)

    /**
     * 한 사용자의 내 방 정렬 인덱스를 통째 다시 만든다. Redis projection 이 비었을 때
     * Mongo(방 watermark + 읽음 위치)로 계산한 결과를 심는 경로다.
     */
    fun rebuildActiveIndex(memberId: String, roomIdToScore: Map<String, Long>)

    fun deleteRoom(id: String, category: ChatRoomCategory, title: String?, memberIds: Set<String>)

    fun getLastReadSeq(roomId: String?, memberId: String): Optional<Long>

    fun findById(id: String): Optional<ChatRoom>

    fun listPopularRooms(category: ChatRoomCategory, limit: Int): ChatRoomCacheLookupResult

    fun listPopularRoomsAfter(
        category: ChatRoomCategory,
        lastRoomId: String,
        lastPopularity: Long,
        limit: Int,
    ): ChatRoomCacheLookupResult

    fun listLatestActiveRooms(memberId: String, limit: Int): ChatRoomCacheLookupResult

    fun listActiveRoomsBefore(memberId: String, lastRoomId: String, score: Long, limit: Int): ChatRoomCacheLookupResult

    fun updateLastReadSeq(id: String, memberId: String, lastReadSeq: Long?)

    fun updateActivityScore(id: String, memberId: String, score: Long)

    fun invalidateMembershipActivity(id: String, memberId: String)

    fun invalidateRoomInfo(id: String)

    /** 방 정보를 지우고(다음 조회가 MongoDB 로 다시 채운다) removeFromCategories 의 인기방 목록에서 방을 뺀다. */
    fun invalidateRoom(id: String, removeFromCategories: Set<ChatRoomCategory>)

    /**
     * 인기방 목록이 있으면 방을 넣고 true. 목록이 없으면 넣지 않고 false — 없는 목록에 방 하나만 넣으면 빠진 방이 있는 목록이 되므로,
     * 호출자는 `PopularChatRoomRefreshUseCase.rebuildIndex` 로 목록을 통째로 만든다.
     */
    fun addToPopularIndex(id: String, category: ChatRoomCategory, popularity: Double): Boolean
}
