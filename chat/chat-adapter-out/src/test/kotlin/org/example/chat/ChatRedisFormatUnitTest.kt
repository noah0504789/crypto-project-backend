package org.example.chat

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.SerializationFeature
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.example.chat.chatmessage.adapter.out.cache.RedisChatMessageCodec
import org.example.chat.chatmessage.domain.model.ChatMessage
import org.example.chat.chatroom.adapter.out.cache.RedisChatRoom
import org.example.chat.chatroom.adapter.out.cache.RedisChatRoomCodec
import org.example.chat.chatroom.domain.model.ChatRoom
import org.example.chat.chatroom.domain.model.ChatRoomCategory
import org.example.chat.exception.ChatCacheException
import org.example.chat.infra.config.RedisConfig
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.data.redis.core.script.RedisScript
import java.time.Instant
import java.time.LocalDateTime

/** 이미 Redis 에 있는 값을 새 서버가 읽을 수 있도록 저장 형식을 고정한다. */
class ChatRedisFormatUnitTest {

    private val mapper: ObjectMapper = ObjectMapper().registerModule(JavaTimeModule())
        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
    private val messageCodec = RedisChatMessageCodec(mapper)
    private val roomCodec = RedisChatRoomCodec(mapper)

    @Test
    @DisplayName("메시지 JSON 을 그대로 쓰고 다시 읽는다")
    fun messageFormat() {
        val message = ChatMessage.rehydrate("m-1", "r-1", "w-1", "hi", INSTANT)
        val json = """{"id":"m-1","roomId":"r-1","writerId":"w-1","content":"hi","createdAt":"2026-01-01T10:00:00"}"""

        assertThat(messageCodec.write(message)).isEqualTo(json)
        assertThat(messageCodec.read(json)).usingRecursiveComparison().isEqualTo(message)
        assertThatThrownBy { messageCodec.read("{") }.isInstanceOf(ChatCacheException::class.java)
    }

    @Test
    @DisplayName("방 hash 필드를 순서까지 그대로 쓰고 다시 읽는다")
    fun roomFormat() {
        val room = ChatRoom.rehydrate(
            "r-1", "u-1", "제목", "설명", ChatRoomCategory.FREE, setOf("u-1"), 3L, 10L, LocalDateTime.of(2026, 1, 1, 10, 0),
        )
        val hash = roomCodec.write(RedisChatRoom.fromDomain(room))

        assertThat(hash.entries.map { "${it.key}=${it.value}" }).containsExactly(
            "id=r-1", "host_id=u-1", "title=제목", "description=설명", "category=FREE", "member_ids=[\"u-1\"]",
            "msg_cnt=3", "last_msg_seq=10", "created_at=2026-01-01T01:00:00Z",
        )
        assertThat(roomCodec.read(hash)).usingRecursiveComparison().isEqualTo(RedisChatRoom.fromDomain(room))
        assertThat(roomCodec.read(hash)!!.createdAtLocalDateTime()).isEqualTo(room.createdAt)
    }

    @Test
    @DisplayName("메시지 수만 있는 hash 는 나머지가 빈 방으로 읽는다")
    fun readsPartialRoom() {
        val room = roomCodec.read(mapOf("msg_cnt" to "1", "last_msg_seq" to "1"))!!

        assertThat(room.id).isNull()
        assertThat(room.category).isNull()
        assertThat(room.memberIds).isEmpty()
        assertThat(room.createdAtLocalDateTime()).isNull()
        assertThat(roomCodec.read(mapOf())).isNull()
    }

    @Test
    @DisplayName("일부 수정은 두 이름 표기를 모두 받아 hash 필드로 바꾼다")
    fun writesPartial() {
        val updated = linkedMapOf<String, Any?>(
            "id" to "r-1", "hostId" to "u-1", "title" to null, "description" to "설명", "category" to ChatRoomCategory.STUDY,
            "memberIds" to setOf("u-1"), "msgCnt" to 1L, "lastMsgSeq" to 2L, "createdAt" to INSTANT, "etc" to 5,
        )

        assertThat(roomCodec.writePartial(updated)).isEqualTo(
            mapOf(
                "id" to "r-1", "host_id" to "u-1", "title" to "", "description" to "설명", "category" to "STUDY",
                "member_ids" to "[\"u-1\"]", "msg_cnt" to "1", "last_msg_seq" to "2",
                "created_at" to "2026-01-01T01:00:00Z", "etc" to "5",
            ),
        )
        assertThat(roomCodec.writePartial(mapOf("host_id" to "u-1", "msg_cnt" to 1L, "category" to "FREE")))
            .isEqualTo(mapOf("host_id" to "u-1", "msg_cnt" to "1", "category" to "FREE"))
    }

    @Test
    @DisplayName("Lua 스크립트는 모두 존재하고 결과 타입을 유지한다")
    fun keepsScripts() {
        val config = RedisConfig()
        val types = RedisConfig::class.java.declaredMethods
            .filter { it.returnType == RedisScript::class.java }
            .associate { method ->
                val script = method.invoke(config) as RedisScript<*>
                assertThat(script.scriptAsString).isNotBlank()
                method.name to script.resultType!!.simpleName
            }

        assertThat(types).isEqualTo(
            mapOf(
                "warmUpChatRoom" to "Boolean", "warmUpChatRoomList" to "Boolean", "rebuildPopularRoomIndex" to "Boolean",
                "deleteChatRoom" to "Boolean", "storeChatMessage" to "Boolean", "warmUpChatMessageList" to "Boolean",
                "deleteChatMessage" to "Long", "removeExpiredChatMessages" to "Long", "listLatestChatMessages" to "List",
                "listChatMessagesBefore" to "List", "invalidateChatRoomActivity" to "Boolean", "addPopularChatRoom" to "Long",
                "invalidateChatRoom" to "Boolean", "updateChatRoomLastReadSeq" to "Boolean",
                "rebuildMyActiveRoomIndex" to "Boolean", "claimDirtyChatRooms" to "List", "projectChatRoomActivity" to "List",
                "reclaimStalledChatRooms" to "List", "rebuildChatRoomActivity" to "Long", "requeueDirtyChatRoom" to "Boolean",
            ),
        )
        assertThat(
            RedisConfig::class.java.declaredMethods.filter { it.returnType == RedisScript::class.java }
                .all { (it.invoke(config) as RedisScript<*>).resultType != Long::class.javaPrimitiveType },
        ).isTrue()
    }

    private companion object {
        val INSTANT: Instant = Instant.parse("2026-01-01T01:00:00Z")
    }
}
