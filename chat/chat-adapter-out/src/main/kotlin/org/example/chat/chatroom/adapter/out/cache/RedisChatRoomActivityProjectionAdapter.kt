package org.example.chat.chatroom.adapter.out.cache

import org.example.chat.chatroom.application.port.out.ChatRoomActivityProjectionPort
import org.example.chat.chatroom.application.service.result.ChatRoomActivityClaim
import org.example.chat.chatroom.application.service.result.ChatRoomActivityProjectionResult
import org.example.chat.chatroom.application.service.result.ChatRoomMemberActivity
import org.example.chat.chatroom.domain.service.MyChatRoomScoreCalculator
import org.example.chat.exception.ChatCacheException
import org.example.chat.infra.properties.ChatCacheProperties
import org.example.chat.infra.redis.RedisCollectionRegistry
import org.example.common.enums.RedisKey.CHAT_MESSAGE_ORDER
import org.example.common.enums.RedisKey.CHAT_ROOM_ACTIVE_BY_MEMBER_INDEX
import org.example.common.enums.RedisKey.CHAT_ROOM_ACTIVITY_INFLIGHT_INDEX
import org.example.common.enums.RedisKey.CHAT_ROOM_ACTIVITY_RECENT_INDEX
import org.example.common.enums.RedisKey.CHAT_ROOM_INFO
import org.example.common.enums.RedisKey.CHAT_ROOM_LAST_READ_SEQ
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.data.redis.core.RedisTemplate
import org.springframework.data.redis.core.script.RedisScript
import org.springframework.stereotype.Repository

/**
 * 방 activity projection 의 Redis 구현. dirty/inflight 인덱스는 모두 `{chat}` 해시태그라
 * 같은 슬롯에 있고, 멤버별 active-room key 는 Lua 안에서 조립한다 — 멤버 수만큼 KEYS 를 실어
 * 보내지 않기 위해서이며, 키 패턴 정의처는 여전히 `RedisKey` 하나다.
 */
@Repository
class RedisChatRoomActivityProjectionAdapter(
    @Qualifier("masterHashRedisTemplate") private val masterHashRedisTemplate: RedisTemplate<String, String>,
    private val registry: RedisCollectionRegistry,
    chatCacheProperties: ChatCacheProperties,
    @Qualifier("claimDirtyChatRooms_lua") private val claimDirtyChatRoomsLua: RedisScript<*>,
    @Qualifier("projectChatRoomActivity_lua") private val projectChatRoomActivityLua: RedisScript<*>,
    @Qualifier("reclaimStalledChatRooms_lua") private val reclaimStalledChatRoomsLua: RedisScript<*>,
    @Qualifier("rebuildChatRoomActivity_lua") private val rebuildChatRoomActivityLua: RedisScript<Long>,
    @Qualifier("requeueDirtyChatRoom_lua") private val requeueDirtyChatRoomLua: RedisScript<Boolean>,
) : ChatRoomActivityProjectionPort {

    private val chatRoomCacheTtlSeconds = chatCacheProperties.roomTtlSeconds()

    override fun claimDirtyRooms(batchSize: Int, nowMs: Long): List<ChatRoomActivityClaim> {
        val claimed = executeForList(
            claimDirtyChatRoomsLua,
            listOf(dirtyKey(), inflightKey()),
            batchSize.toString(),
            nowMs.toString(),
        )

        return claimed.chunked(2)
            .filter { it.size == 2 }
            .map { (roomId, activityMs) -> ChatRoomActivityClaim(roomId, activityMs.toDouble().toLong()) }
    }

    override fun project(roomId: String, claimedActivityMs: Long): ChatRoomActivityProjectionResult {
        val keys = listOf(
            CHAT_ROOM_INFO.keyFor(roomId),
            CHAT_ROOM_LAST_READ_SEQ.keyFor(roomId),
            CHAT_MESSAGE_ORDER.keyFor(roomId),
            inflightKey(),
        )
        val projected = executeForList(
            projectChatRoomActivityLua,
            keys,
            roomId,
            CHAT_ROOM_ACTIVE_BY_MEMBER_INDEX.identifierPrefix(),
            CHAT_ROOM_ACTIVE_BY_MEMBER_INDEX.identifierSuffix(),
            MyChatRoomScoreCalculator.UNREAD_PRIORITY_WEIGHT.toString(),
            claimedActivityMs.toString(),
        )
        if (projected.size < 2) {
            throw ChatCacheException("[redis] chatroom activity projection returned no result. roomId=$roomId")
        }

        val updatedMembers = projected[0].toInt()
        if (updatedMembers < 0) {
            return ChatRoomActivityProjectionResult.ofCacheMiss()
        }

        return ChatRoomActivityProjectionResult.of(updatedMembers, projected[1].toInt())
    }

    override fun reclaimStalledRooms(staleBeforeMs: Long, batchSize: Int, nowMs: Long): List<String> = executeForList(
        reclaimStalledChatRoomsLua,
        listOf(inflightKey()),
        staleBeforeMs.toString(),
        batchSize.toString(),
        nowMs.toString(),
    )

    override fun rebuild(roomId: String, memberActivities: List<ChatRoomMemberActivity>) {
        val keys = listOf(CHAT_ROOM_LAST_READ_SEQ.keyFor(roomId), inflightKey())
        val args = listOf(
            roomId,
            CHAT_ROOM_ACTIVE_BY_MEMBER_INDEX.identifierPrefix(),
            CHAT_ROOM_ACTIVE_BY_MEMBER_INDEX.identifierSuffix(),
            chatRoomCacheTtlSeconds,
            memberActivities.size.toString(),
        ) + memberActivities.flatMap { listOf(it.memberId, it.lastMsgReadSeq.toString(), it.score.toString()) }

        val rebuilt: Long? = masterHashRedisTemplate.execute(rebuildChatRoomActivityLua, keys, *args.toTypedArray())
        if (rebuilt == null || rebuilt < 0) {
            throw ChatCacheException("[redis] chatroom activity rebuild failed. roomId=$roomId")
        }
    }

    override fun requeueDirty(roomId: String, activityMs: Long) {
        val requeued: Boolean? = masterHashRedisTemplate.execute(
            requeueDirtyChatRoomLua,
            listOf(dirtyKey(), inflightKey()),
            roomId,
            activityMs.toString(),
        )
        if (requeued != true) {
            throw ChatCacheException("[redis] chatroom activity requeue failed. roomId=$roomId")
        }
    }

    override fun discard(roomId: String) {
        registry.getMasterZSet(inflightKey()).remove(roomId)
        registry.getMasterZSet(dirtyKey()).remove(roomId)
    }

    override fun countDirtyRooms(): Long = registry.getMasterZSet(dirtyKey()).size.toLong()

    private fun executeForList(script: RedisScript<*>, keys: List<String>, vararg args: String): List<String> =
        (masterHashRedisTemplate.execute(script, keys, *args) as List<*>?).orEmpty().map { it.toString() }

    private fun dirtyKey(): String = CHAT_ROOM_ACTIVITY_RECENT_INDEX.keyFor()

    private fun inflightKey(): String = CHAT_ROOM_ACTIVITY_INFLIGHT_INDEX.keyFor()
}
