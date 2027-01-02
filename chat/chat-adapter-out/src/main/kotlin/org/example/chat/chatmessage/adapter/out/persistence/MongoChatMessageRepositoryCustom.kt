package org.example.chat.chatmessage.adapter.out.persistence

import org.bson.types.ObjectId
import java.time.Instant
import java.util.Optional

/** 캐시 repair 가 부르는 조회(FromPrimary·listLatest*·listMessagesBefore)는 `chat.cache-repair.query-timeout` 으로 끊는다. */
interface MongoChatMessageRepositoryCustom {

    fun findLatestByRoomIdFromPrimary(roomId: ObjectId): Optional<MongoChatMessage>

    fun listLatestMessages(roomId: ObjectId, limit: Int): List<MongoChatMessage>

    fun findLatestMessageExcluding(roomId: String, excludedMsgId: String): Optional<MongoChatMessage>

    fun findLatestByRoomIdFromSecondary(roomId: ObjectId?): Optional<MongoChatMessage>

    fun listMessagesBefore(
        roomId: ObjectId,
        lastMsgId: ObjectId,
        lastCreatedAt: Instant,
        limit: Int,
    ): List<MongoChatMessage>

    fun listLatestMessagesByRoomIds(roomIds: List<ObjectId>?): List<MongoChatMessage>

    fun listLatestMessagesByRoomIdsFromSecondary(roomIds: List<ObjectId>?): List<MongoChatMessage>

    /** 같은 _id 의 문서(삭제 표식 포함)가 없는 것만 넣고, 실제로 넣은 _id 를 돌려준다. */
    fun insertIfAbsent(messages: List<MongoChatMessage>): Set<ObjectId>

    fun softDeleteByRoomId(roomId: ObjectId)

    /** _id·방이 맞는 문서를 삭제 표식으로 바꾸거나 새로 만든다. 바뀌기 전 문서를 돌려준다(새로 만들었으면 empty). */
    fun markDeleted(id: ObjectId, roomId: ObjectId, now: Instant): Optional<MongoChatMessage>
}
