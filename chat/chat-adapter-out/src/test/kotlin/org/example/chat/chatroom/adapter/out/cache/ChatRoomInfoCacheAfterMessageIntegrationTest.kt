package org.example.chat.chatroom.adapter.out.cache

import config.TestRedisConfig
import org.assertj.core.api.Assertions.assertThat
import org.example.chat.chatmessage.adapter.out.cache.RedisChatMessageAdapter
import org.example.chat.chatmessage.domain.model.ChatMessage
import org.example.chat.chatroom.domain.model.ChatRoom
import org.example.chat.chatroom.domain.model.ChatRoomCategory
import org.example.common.enums.RedisKey
import org.example.common.test.config.TestBootApplication
import org.example.common.test.testcontainer.RedisTestContainerInitializer
import org.example.common.time.Clock
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.data.redis.DataRedisTest
import org.springframework.data.redis.core.RedisTemplate
import org.springframework.test.context.ContextConfiguration
import org.springframework.test.context.bean.override.mockito.MockitoBean
import java.time.LocalDateTime

@DataRedisTest(properties = ["spring.data.redis.repositories.enabled=false"])
@ContextConfiguration(
    classes = [TestBootApplication::class, TestRedisConfig::class],
    initializers = [RedisTestContainerInitializer::class],
)
class ChatRoomInfoCacheAfterMessageIntegrationTest {

    @Autowired
    private lateinit var messageCache: RedisChatMessageAdapter

    @Autowired
    private lateinit var roomCache: RedisChatRoomAdapter

    @Autowired
    private lateinit var masterHashRedisTemplate: RedisTemplate<String, String>

    @MockitoBean
    private lateinit var clock: Clock

    private val roomInfoKey = RedisKey.CHAT_ROOM_INFO.keyFor(ROOM_ID)
    private val lastReadKey = RedisKey.CHAT_ROOM_LAST_READ_SEQ.keyFor(ROOM_ID)

    @BeforeEach
    fun setUp() {
        masterHashRedisTemplate.connectionFactory!!.connection.use { it.serverCommands().flushDb() }
    }

    @Test
    @DisplayName("방 캐시가 지워진 뒤 메시지를 저장해도 방 캐시를 만들지 않고, 메시지와 dirty 표시는 남긴다")
    fun saveWithoutRoomCache() {
        // given
        roomCache.warmUp(room())
        roomCache.invalidateRoom(ROOM_ID, emptySet())

        // when
        messageCache.save(message())

        // then
        assertThat(masterHashRedisTemplate.hasKey(roomInfoKey)).isFalse()
        assertThat(roomCache.findById(ROOM_ID)).isEmpty()
        assertThat(messageCache.listLatestMessages(ROOM_ID, 10).map { it.id }).containsExactly(MESSAGE_ID)
        assertThat(masterHashRedisTemplate.opsForZSet().score(RedisKey.CHAT_ROOM_ACTIVITY_RECENT_INDEX.keyFor(), ROOM_ID))
            .isNotNull()
    }

    @Test
    @DisplayName("방 캐시가 없으면 순번을 알 수 없으므로 작성자의 읽음 위치를 바꾸지 않는다")
    fun saveWithoutRoomCacheKeepsLastRead() {
        // when
        messageCache.save(message())

        // then
        assertThat(masterHashRedisTemplate.hasKey(lastReadKey)).isFalse()
    }

    @Test
    @DisplayName("방 캐시가 있으면 메시지 수·순번·작성자 읽음 위치를 올리고 만료 시간을 유지한다")
    fun saveWithRoomCache() {
        // given
        roomCache.warmUp(room())

        // when
        messageCache.save(message())

        // then
        val cached = roomCache.findById(ROOM_ID).orElseThrow()
        assertThat(cached.msgCnt).isEqualTo(4L)
        assertThat(cached.lastMsgSeq).isEqualTo(6L)
        assertThat(cached.memberIds).containsExactly(WRITER_ID)
        assertThat(roomCache.getLastReadSeq(ROOM_ID, WRITER_ID)).contains(6L)
        assertThat(masterHashRedisTemplate.getExpire(roomInfoKey)).isPositive()
    }

    @Test
    @DisplayName("이미 만들어진 불완전한 방 캐시는 없는 것으로 보고, 다시 채우면 만료 시간까지 정상으로 돌아온다")
    fun partialRoomCacheIsMissAndRepaired() {
        // given
        masterHashRedisTemplate.opsForHash<String, String>()
            .putAll(roomInfoKey, mapOf("msg_cnt" to "1", "last_msg_seq" to "1"))

        // when
        messageCache.save(message())

        // then
        assertThat(roomCache.findById(ROOM_ID)).isEmpty()
        assertThat(masterHashRedisTemplate.opsForHash<String, String>().get(roomInfoKey, "msg_cnt")).isEqualTo("1")

        roomCache.warmUp(room())

        val repaired = roomCache.findById(ROOM_ID).orElseThrow()
        assertThat(repaired.id).isEqualTo(ROOM_ID)
        assertThat(repaired.msgCnt).isEqualTo(3L)
        assertThat(repaired.lastMsgSeq).isEqualTo(5L)
        assertThat(masterHashRedisTemplate.getExpire(roomInfoKey)).isPositive()
    }

    private fun room(): ChatRoom = ChatRoom.rehydrate(
        ROOM_ID, WRITER_ID, "방", "설명", ChatRoomCategory.FREE, setOf(WRITER_ID), 3L, 5L, CREATED_AT,
    )

    private fun message(): ChatMessage = ChatMessage.create(MESSAGE_ID, ROOM_ID, WRITER_ID, "안녕", CREATED_AT)

    private companion object {
        const val ROOM_ID = "000000000000000000000001"
        const val MESSAGE_ID = "100000000000000000000001"
        const val WRITER_ID = "writer-1"
        val CREATED_AT: LocalDateTime = LocalDateTime.of(2026, 1, 1, 10, 0)
    }
}
