package org.example.chat.chatroom.adapter.out.persistence

import org.bson.types.ObjectId
import org.example.chat.chatroom.domain.model.ChatRoomCategory
import java.time.Instant
import java.util.Optional

/** 캐시 repair 가 부르는 조회(FromPrimary·listByIds·listPopular*)는 `chat.cache-repair.query-timeout` 으로 끊는다. */
interface MongoChatRoomRepositoryCustom {

    fun findByIdAndDeletedFalseFromPrimary(id: ObjectId): Optional<MongoChatRoom>

    fun findByIdAndDeletedFalseFromSecondary(id: ObjectId?): Optional<MongoChatRoom>

    fun listByIdsAndDeletedFalse(ids: List<ObjectId>): List<MongoChatRoom>

    fun listPopularRooms(category: ChatRoomCategory, offset: Int, limit: Int): List<MongoChatRoom>

    fun listPopularRoomsAfter(
        category: ChatRoomCategory,
        lastRoomId: String,
        lastPopularity: Long,
        limit: Int,
    ): List<MongoChatRoom>

    fun listAllByCategory(category: ChatRoomCategory): List<MongoChatRoom>

    fun bulkUpdatePopularity(roomIdToPopularity: Map<String, Long>)

    fun updateRoomAndReturn(roomId: ObjectId, updates: Map<String, Any>): Optional<MongoChatRoom>

    fun updateMessageState(roomId: ObjectId, count: Int, lastMessageCreatedAt: Instant): Optional<MongoChatRoom>

    fun incrementRoomField(roomId: ObjectId, field: String, delta: Int)

    fun addMemberToOpenRoom(roomId: ObjectId, userId: String): Boolean

    fun removeMemberAndCloseIfEmpty(roomId: ObjectId, userId: String): Optional<MongoChatRoom>

    fun close(roomId: ObjectId): Boolean

    fun findIdsPendingCleanup(limit: Int): List<ObjectId>

    fun clearCleanupPending(roomId: ObjectId)
}
