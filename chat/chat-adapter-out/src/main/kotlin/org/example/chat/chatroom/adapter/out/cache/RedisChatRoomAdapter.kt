package org.example.chat.chatroom.adapter.out.cache

import org.example.chat.chatmessage.domain.model.ChatMessage
import org.example.chat.chatroom.application.port.out.ChatRoomCachePort
import org.example.chat.chatroom.application.service.result.ChatRoomCacheLookupResult
import org.example.chat.chatroom.domain.model.ChatRoom
import org.example.chat.chatroom.domain.model.ChatRoomCategory
import org.example.chat.exception.ChatCacheException
import org.example.chat.infra.properties.ChatCacheProperties
import org.example.chat.infra.redis.RedisCollectionRegistry
import org.example.common.enums.RedisKey.CHAT_MESSAGE_ACCESS_BY_ROOM_INDEX
import org.example.common.enums.RedisKey.CHAT_MESSAGE_BODY
import org.example.common.enums.RedisKey.CHAT_MESSAGE_ORDER
import org.example.common.enums.RedisKey.CHAT_ROOM_ACTIVE_BY_MEMBER_INDEX
import org.example.common.enums.RedisKey.CHAT_ROOM_INFO
import org.example.common.enums.RedisKey.CHAT_ROOM_LAST_READ_SEQ
import org.example.common.enums.RedisKey.CHAT_ROOM_POPULAR_BY_CATEGORY_INDEX
import org.example.common.redis.codec.RedisHashCodec
import org.example.common.redis.codec.RedisValueCodec
import org.example.common.redis.failover.CacheFailOpen
import org.example.common.redis.operation.StringRedisHashOperations
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.dao.QueryTimeoutException
import org.springframework.data.redis.RedisConnectionFailureException
import org.springframework.data.redis.RedisSystemException
import org.springframework.data.redis.core.RedisTemplate
import org.springframework.data.redis.core.ZSetOperations
import org.springframework.data.redis.core.script.RedisScript
import org.springframework.stereotype.Repository
import java.util.Optional

@Repository
class RedisChatRoomAdapter(
    @Qualifier("masterHashRedisTemplate") private val masterHashRedisTemplate: RedisTemplate<String, String>,
    @Qualifier("replicaHashRedisTemplate") private val replicaHashRedisTemplate: RedisTemplate<String, String>,
    private val hash: StringRedisHashOperations,
    @Qualifier("redisChatRoomCodec") private val redisChatRoomCodec: RedisHashCodec<RedisChatRoom>,
    @Qualifier("redisChatMessageCodec") private val redisChatMessageCodec: RedisValueCodec<ChatMessage>,
    private val registry: RedisCollectionRegistry,
    @Qualifier("warmUpChatRoom_lua") private val warmUpChatRoomLua: RedisScript<Boolean>,
    @Qualifier("warmUpChatRoomList_lua") private val warmUpChatRoomListLua: RedisScript<Boolean>,
    @Qualifier("deleteChatRoom_lua") private val deleteChatRoomLua: RedisScript<Boolean>,
    @Qualifier("invalidateChatRoomActivity_lua") private val invalidateChatRoomActivityLua: RedisScript<Boolean>,
    @Qualifier("invalidateChatRoom_lua") private val invalidateChatRoomLua: RedisScript<Boolean>,
    @Qualifier("addPopularChatRoom_lua") private val addPopularChatRoomLua: RedisScript<Long>,
    @Qualifier("rebuildPopularRoomIndex_lua") private val rebuildPopularRoomIndexLua: RedisScript<Boolean>,
    @Qualifier("updateChatRoomLastReadSeq_lua") private val updateChatRoomLastReadSeqLua: RedisScript<Boolean>,
    @Qualifier("rebuildMyActiveRoomIndex_lua") private val rebuildMyActiveRoomIndexLua: RedisScript<Boolean>,
    @Qualifier("listLatestChatMessages_lua") private val listLatestChatMessagesLua: RedisScript<*>,
    chatCacheProperties: ChatCacheProperties,
) : ChatRoomCachePort {

    private val log = LoggerFactory.getLogger(javaClass)
    private val chatRoomCacheTtlSeconds = chatCacheProperties.roomTtlSeconds()

    override fun listPopularRooms(category: ChatRoomCategory, limit: Int): ChatRoomCacheLookupResult {
        val key = popularKey(category)

        return lookupByOrderedIds(
            readIndexSafely(key) {
                registry.getReplicaZSet(key).reverseRange(0, limit - 1L).filterNotNull()
            },
        )
    }

    override fun listPopularRoomsAfter(
        category: ChatRoomCategory,
        lastRoomId: String,
        lastPopularity: Long,
        limit: Int,
    ): ChatRoomCacheLookupResult {
        val key = popularKey(category)

        return lookupByOrderedIds(
            readIndexSafely(key) {
                readIndexAfter(replicaHashRedisTemplate.opsForZSet(), key, lastRoomId, lastPopularity, limit)
            },
        )
    }

    override fun listLatestActiveRooms(memberId: String, limit: Int): ChatRoomCacheLookupResult {
        val key = CHAT_ROOM_ACTIVE_BY_MEMBER_INDEX.keyFor(memberId)

        return lookupByOrderedIds(
            readIndexSafely(key) {
                registry.getMasterZSet(key).reverseRange(0, limit - 1L).filterNotNull()
            },
        )
    }

    override fun listActiveRoomsBefore(
        memberId: String,
        lastRoomId: String,
        score: Long,
        limit: Int,
    ): ChatRoomCacheLookupResult {
        val key = CHAT_ROOM_ACTIVE_BY_MEMBER_INDEX.keyFor(memberId)

        return lookupByOrderedIds(
            readIndexSafely(key) {
                readIndexAfter(masterHashRedisTemplate.opsForZSet(), key, lastRoomId, score, limit)
            },
        )
    }

    private fun readIndexAfter(
        zSet: ZSetOperations<String, String>,
        key: String,
        lastRoomId: String,
        lastScore: Long,
        limit: Int,
    ): List<String> {
        val score = lastScore.toDouble()
        val lowerScores = zSet.reverseRangeByScore(
            key, Double.NEGATIVE_INFINITY, Math.nextDown(score), 0L, limit.toLong(),
        ).orEmpty()
        val tiedScores = zSet.reverseRangeByScoreWithScores(key, score, score, 0L, limit * 2L).orEmpty()
            .mapNotNull { it.value }
            .filter { it < lastRoomId }

        return (tiedScores + lowerScores.filterNotNull()).take(limit)
    }

    private fun readIndexSafely(key: String, read: () -> List<String>): List<String> =
        try {
            read()
        } catch (e: RuntimeException) {
            if (!e.isRedisFailure()) {
                throw e
            }
            log.warn("[cache] room index lookup failed. key={}", key, e)
            emptyList()
        }

    @CacheFailOpen
    override fun findById(id: String): Optional<ChatRoom> {
        val source: Map<String, String>? = hash.find(CHAT_ROOM_INFO.keyFor(id))
        // ID 없는 hash 는 예전 메시지 저장이 메시지 수만 남긴 것이다. 없는 것으로 보고 다시 채우게 한다.
        if (source == null || source["id"].isNullOrBlank()) {
            return Optional.empty()
        }

        val redisRoom = redisChatRoomCodec.read(source)
        return Optional.of(
            ChatRoom.rehydrateWithLatest(
                redisRoom.id,
                redisRoom.hostId,
                redisRoom.title,
                redisRoom.description,
                redisRoom.category,
                redisRoom.memberIds,
                redisRoom.msgCnt,
                redisRoom.lastMsgSeq,
                findLastMessage(id),
                redisRoom.createdAtLocalDateTime(),
            ),
        )
    }

    @CacheFailOpen
    override fun getLastReadSeq(roomId: String?, memberId: String): Optional<Long> {
        val lastReadSeq: String? = hash.findField(CHAT_ROOM_LAST_READ_SEQ.keyFor(roomId), memberId)

        return if (lastReadSeq.isNullOrBlank()) Optional.empty() else Optional.of(lastReadSeq.toLong())
    }

    override fun warmUp(room: ChatRoom) {
        if (!masterHashRedisTemplate.execute(warmUpChatRoomLua, warmUpKeys(room), *warmUpArgs(room).toTypedArray())) {
            throw ChatCacheException("[redis] chatroom warmUp() failed!")
        }
    }

    override fun warmUpList(rooms: List<ChatRoom>) {
        val keys = rooms.flatMap { warmUpKeys(it) }
        val args = listOf(rooms.size.toString()) + rooms.flatMap { warmUpArgs(it) }

        if (!masterHashRedisTemplate.execute(warmUpChatRoomListLua, keys, *args.toTypedArray())) {
            throw ChatCacheException("[redis] chatroom warmUpList() failed!")
        }
    }

    override fun rebuildPopularIndex(category: ChatRoomCategory, rooms: List<ChatRoom>) {
        val args = listOf(chatRoomCacheTtlSeconds, rooms.size.toString()) +
            rooms.flatMap { listOf(it.popularity().toString(), it.id!!) }

        if (
            !masterHashRedisTemplate.execute(
                rebuildPopularRoomIndexLua,
                listOf(popularKey(category)),
                *args.toTypedArray(),
            )
        ) {
            throw ChatCacheException("[redis] chatroom rebuildPopularIndex() failed!")
        }
    }

    override fun rebuildActiveIndex(memberId: String, roomIdToScore: Map<String, Long>) {
        val keys = listOf(CHAT_ROOM_ACTIVE_BY_MEMBER_INDEX.keyFor(memberId))
        val args = listOf(roomIdToScore.size.toString()) +
            roomIdToScore.flatMap { (roomId, score) -> listOf(score.toString(), roomId) }

        if (!masterHashRedisTemplate.execute(rebuildMyActiveRoomIndexLua, keys, *args.toTypedArray())) {
            throw ChatCacheException("[redis] chatroom rebuildActiveIndex() failed!")
        }
    }

    override fun deleteRoom(id: String, category: ChatRoomCategory, title: String?, memberIds: Set<String>) {
        val keys = listOf(
            CHAT_MESSAGE_ORDER.keyFor(id),
            CHAT_MESSAGE_BODY.keyFor(id),
            CHAT_MESSAGE_ACCESS_BY_ROOM_INDEX.keyFor(id),
            CHAT_ROOM_INFO.keyFor(id),
            CHAT_ROOM_LAST_READ_SEQ.keyFor(id),
            popularKey(category),
        ) + memberIds.map { CHAT_ROOM_ACTIVE_BY_MEMBER_INDEX.keyFor(it) }

        if (!masterHashRedisTemplate.execute(deleteChatRoomLua, keys, id)) {
            throw ChatCacheException("[redis] chatroom delete() failed!")
        }
    }

    override fun updateLastReadSeq(id: String, memberId: String, lastReadSeq: Long?) {
        val keys = listOf(CHAT_ROOM_LAST_READ_SEQ.keyFor(id))

        if (
            !masterHashRedisTemplate.execute(
                updateChatRoomLastReadSeqLua,
                keys,
                memberId,
                (lastReadSeq ?: 0L).toString(),
            )
        ) {
            throw ChatCacheException("[redis] chatroom updateLastReadSeq() failed!")
        }
    }

    override fun updateActivityScore(id: String, memberId: String, score: Long) {
        registry.getMasterZSet(CHAT_ROOM_ACTIVE_BY_MEMBER_INDEX.keyFor(memberId)).add(id, score.toDouble())
    }

    override fun invalidateMembershipActivity(id: String, memberId: String) {
        val keys = listOf(CHAT_ROOM_LAST_READ_SEQ.keyFor(id), CHAT_ROOM_ACTIVE_BY_MEMBER_INDEX.keyFor(memberId))

        if (!masterHashRedisTemplate.execute(invalidateChatRoomActivityLua, keys, id, memberId)) {
            throw ChatCacheException("[redis] chatroom invalidateActivity() failed!")
        }
    }

    override fun invalidateRoomInfo(id: String) {
        if (!masterHashRedisTemplate.execute(invalidateChatRoomLua, listOf(CHAT_ROOM_INFO.keyFor(id)), id)) {
            throw ChatCacheException("[redis] chatroom invalidateInfo() failed!")
        }
    }

    override fun invalidateRoom(id: String, removeFromCategories: Set<ChatRoomCategory>) {
        val keys = listOf(CHAT_ROOM_INFO.keyFor(id)) + removeFromCategories.map { popularKey(it) }

        if (!masterHashRedisTemplate.execute(invalidateChatRoomLua, keys, id)) {
            throw ChatCacheException("[redis] chatroom invalidate() failed!")
        }
    }

    override fun addToPopularIndex(id: String, category: ChatRoomCategory, popularity: Double): Boolean {
        val result: Long? = masterHashRedisTemplate.execute(
            addPopularChatRoomLua,
            listOf(popularKey(category)),
            id,
            popularity.toString(),
        )
        if (result == null || result < 0) {
            throw ChatCacheException("[redis] chatroom addToPopularIndex() failed!")
        }

        return result == 1L
    }

    private fun findLastMessage(roomId: String): ChatMessage? =
        try {
            // 방 조회마다 불려 순서·본문을 한 번의 왕복으로 읽는다.
            val bodies = masterHashRedisTemplate.execute(
                listLatestChatMessagesLua,
                listOf(CHAT_MESSAGE_ORDER.keyFor(roomId), CHAT_MESSAGE_BODY.keyFor(roomId)),
                "1",
            ) as List<*>?

            bodies?.firstOrNull { it != null }?.let { redisChatMessageCodec.read(it as String) }
        } catch (e: RuntimeException) {
            if (!e.isRedisFailure()) {
                throw e
            }
            log.warn("[cache] latest message lookup failed. roomId={}", roomId, e)
            null
        }

    private fun lookupByOrderedIds(orderedIds: List<String>): ChatRoomCacheLookupResult {
        val hits = mutableListOf<ChatRoom>()
        val misses = mutableListOf<String>()

        orderedIds.forEach { roomId ->
            try {
                findById(roomId).ifPresentOrElse({ hits += it }, { misses += roomId })
            } catch (e: RuntimeException) {
                if (!e.isRedisFailure()) {
                    throw e
                }
                log.warn("[cache] room lookup failed. roomId={}", roomId, e)
                misses += roomId
            }
        }

        return ChatRoomCacheLookupResult(orderedIds, hits, misses)
    }

    private fun popularKey(category: ChatRoomCategory): String =
        CHAT_ROOM_POPULAR_BY_CATEGORY_INDEX.keyFor(category.name)

    private fun warmUpKeys(room: ChatRoom): List<String> =
        listOf(CHAT_ROOM_INFO.keyFor(room.id), popularKey(room.category!!))

    private fun warmUpArgs(room: ChatRoom): List<String> {
        val info = redisChatRoomCodec.write(RedisChatRoom.fromDomain(room))

        return listOf(room.id!!, room.popularity().toString(), info.size.toString()) +
            info.flatMap { (field, value) -> listOf(field, value.orEmpty()) } +
            chatRoomCacheTtlSeconds
    }

    private fun RuntimeException.isRedisFailure(): Boolean =
        this is RedisConnectionFailureException || this is RedisSystemException || this is QueryTimeoutException
}
