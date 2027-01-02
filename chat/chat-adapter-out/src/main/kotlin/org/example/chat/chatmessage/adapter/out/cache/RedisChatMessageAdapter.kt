package org.example.chat.chatmessage.adapter.out.cache

import org.example.chat.chatmessage.application.port.out.ChatMessageCachePort
import org.example.chat.chatmessage.domain.model.ChatMessage
import org.example.chat.exception.ChatCacheException
import org.example.chat.exception.TemporaryChatCacheException
import org.example.common.enums.RedisKey.CHAT_MESSAGE_ACCESS_BY_ROOM_INDEX
import org.example.common.enums.RedisKey.CHAT_MESSAGE_BODY
import org.example.common.enums.RedisKey.CHAT_MESSAGE_DELETED
import org.example.common.enums.RedisKey.CHAT_MESSAGE_ORDER
import org.example.common.enums.RedisKey.CHAT_ROOM_ACTIVE_BY_MEMBER_INDEX
import org.example.common.enums.RedisKey.CHAT_ROOM_ACTIVITY_RECENT_INDEX
import org.example.common.enums.RedisKey.CHAT_ROOM_INFO
import org.example.common.enums.RedisKey.CHAT_ROOM_LAST_READ_SEQ
import org.example.common.redis.codec.RedisValueCodec
import org.example.common.redis.failover.CacheFailOpen
import org.example.common.time.Clock
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.dao.QueryTimeoutException
import org.springframework.data.redis.RedisConnectionFailureException
import org.springframework.data.redis.RedisSystemException
import org.springframework.data.redis.core.RedisTemplate
import org.springframework.data.redis.core.script.RedisScript
import org.springframework.stereotype.Repository
import java.time.Duration

@Repository
class RedisChatMessageAdapter(
    @Qualifier("masterHashRedisTemplate") private val masterHashRedisTemplate: RedisTemplate<String, String>,
    @Qualifier("redisChatMessageCodec") private val redisChatMessageCodec: RedisValueCodec<ChatMessage>,
    @Qualifier("storeChatMessage_lua") private val storeChatMessageLua: RedisScript<Boolean>,
    @Qualifier("warmUpChatMessageList_lua") private val warmUpChatMessageListLua: RedisScript<Boolean>,
    @Qualifier("deleteChatMessage_lua") private val deleteChatMessageLua: RedisScript<Long>,
    @Qualifier("listLatestChatMessages_lua") private val listLatestChatMessagesLua: RedisScript<*>,
    @Qualifier("listChatMessagesBefore_lua") private val listChatMessagesBeforeLua: RedisScript<*>,
    private val clock: Clock,
) : ChatMessageCachePort {

    private val log = LoggerFactory.getLogger(javaClass)

    @CacheFailOpen
    override fun listLatestMessages(roomId: String, limit: Int): List<ChatMessage> = readBodies(
        masterHashRedisTemplate.execute(
            listLatestChatMessagesLua,
            messageKeys(roomId),
            limit.toString(),
            clock.nowMs().toString(),
        ),
    )

    @CacheFailOpen
    override fun listMessagesBefore(
        roomId: String,
        lastMsgId: String,
        lastCreatedAtMs: Long,
        limit: Int,
    ): List<ChatMessage> = readBodies(
        masterHashRedisTemplate.execute(
            listChatMessagesBeforeLua,
            messageKeys(roomId),
            lastMsgId,
            lastCreatedAtMs.toString(),
            limit.toString(),
            clock.nowMs().toString(),
        ),
    )

    // 조회·채우기 Lua 가 다룬 메시지의 접근 기록(7일 정리 기준)도 같은 원자 단위로 남긴다.
    private fun messageKeys(roomId: String): List<String> = listOf(
        CHAT_MESSAGE_ORDER.keyFor(roomId),
        CHAT_MESSAGE_BODY.keyFor(roomId),
        CHAT_MESSAGE_ACCESS_BY_ROOM_INDEX.keyFor(roomId),
    )

    // 순서 목록에 있어도 그 사이 삭제로 본문이 빠졌을 수 있어 비어 있는 본문은 건너뛴다.
    private fun readBodies(bodies: Any?): List<ChatMessage> =
        (bodies as List<*>?).orEmpty().filterNotNull().map { redisChatMessageCodec.read(it as String) }

    override fun save(message: ChatMessage) {
        val id = message.id
        val roomId = message.roomId
        val writerId = message.writerId

        // 멤버별 정렬 점수는 여기서 갱신하지 않는다. 방을 dirty 로 표시하면 projector 가
        // 방 단위로 한 번에 반영한다(→ ChatRoomActivityProjectionPort).
        val keys = listOf(
            CHAT_MESSAGE_ORDER.keyFor(roomId),
            CHAT_MESSAGE_BODY.keyFor(roomId),
            CHAT_MESSAGE_ACCESS_BY_ROOM_INDEX.keyFor(roomId),
            CHAT_ROOM_INFO.keyFor(roomId),
            CHAT_ROOM_LAST_READ_SEQ.keyFor(roomId),
            CHAT_ROOM_ACTIVITY_RECENT_INDEX.keyFor(),
            CHAT_ROOM_ACTIVE_BY_MEMBER_INDEX.keyFor(writerId),
            CHAT_MESSAGE_DELETED.keyFor(id),
        )
        val stored = masterHashRedisTemplate.execute(
            storeChatMessageLua,
            keys,
            id,
            roomId,
            message.createdAtInstant().toString(),
            message.createdAtEpochMillis().toString(),
            message.content,
            writerId,
            redisChatMessageCodec.write(message),
        )

        if (!stored) {
            throw ChatCacheException("[redis] chatmessage save failed!")
        }
    }

    override fun refill(message: ChatMessage, stored: Boolean) {
        try {
            save(message)
            if (stored) {
                masterHashRedisTemplate.unlink(CHAT_ROOM_INFO.keyFor(message.roomId))
            }
        } catch (e: RuntimeException) {
            if (e is RedisConnectionFailureException || e is RedisSystemException || e is QueryTimeoutException) {
                throw TemporaryChatCacheException("[redis] chatmessage refill failed. messageId=${message.id}", e)
            }
            throw e
        }
    }

    override fun warmUpList(messages: List<ChatMessage>, roomId: String) {
        val keys = messageKeys(roomId) + messages.map { CHAT_MESSAGE_DELETED.keyFor(it.id) }
        val args = listOf(messages.size.toString(), clock.nowMs().toString()) +
            messages.flatMap { listOf(it.createdAtEpochMillis().toString(), it.id, redisChatMessageCodec.write(it)) }

        if (!masterHashRedisTemplate.execute(warmUpChatMessageListLua, keys, *args.toTypedArray())) {
            throw ChatCacheException("[redis] chatmessage warmUpMessages failed!")
        }
    }

    override fun hardDelete(id: String, roomId: String, fallbackMsgCreatedAtMs: Long) {
        val keys = listOf(
            CHAT_MESSAGE_ORDER.keyFor(roomId),
            CHAT_MESSAGE_BODY.keyFor(roomId),
            CHAT_MESSAGE_ACCESS_BY_ROOM_INDEX.keyFor(roomId),
            CHAT_ROOM_INFO.keyFor(roomId),
            CHAT_ROOM_ACTIVITY_RECENT_INDEX.keyFor(),
            CHAT_MESSAGE_DELETED.keyFor(id),
        )

        // 삭제 뒤 정렬 점수 보정은 projector 에 맡긴다. 남은 최신 메시지 기준으로 다시 계산된다.
        val result = masterHashRedisTemplate.execute(
            deleteChatMessageLua,
            keys,
            id,
            roomId,
            fallbackMsgCreatedAtMs.toString(),
            DELETED_MARKER_TTL.toSeconds().toString(),
        )

        when (result) {
            1L -> log.info("[redis] chatmessage delete applied. messageId={}, roomId={}", id, roomId)
            2L -> log.info("[redis] chatmessage delete skipped. not in cache. messageId={}, roomId={}", id, roomId)
            else -> throw ChatCacheException("[redis] chatmessage delete failed! unknown result=$result")
        }
    }

    private companion object {

        // 저장 요청의 커밋과 그 뒤 캐시 반영 사이는 짧다. 게이트웨이 저장 deadline 과 삭제 재시도를 넉넉히 덮는 길이다.
        val DELETED_MARKER_TTL: Duration = Duration.ofMinutes(10)
    }
}
