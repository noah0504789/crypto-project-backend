package org.example.chat

import org.assertj.core.api.Assertions.assertThat
import org.bson.Document
import org.bson.types.ObjectId
import org.example.chat.chatmessage.adapter.out.persistence.MongoChatMessage
import org.example.chat.chatmessage.domain.model.ChatMessage
import org.example.chat.chatroom.adapter.out.persistence.MongoChatRoom
import org.example.chat.chatroom.adapter.out.persistence.MongoChatRoomMembership
import org.example.chat.chatroom.domain.model.ChatRoom
import org.example.chat.chatroom.domain.model.ChatRoomCategory
import org.example.chat.infra.config.MongoConfig
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.data.mongodb.core.convert.DefaultMongoTypeMapper
import org.springframework.data.mongodb.core.convert.MappingMongoConverter
import org.springframework.data.mongodb.core.convert.NoOpDbRefResolver
import org.springframework.data.mongodb.core.index.MongoPersistentEntityIndexResolver
import org.springframework.data.mongodb.core.mapping.MongoMappingContext
import java.time.Instant
import java.time.LocalDateTime
import java.util.Date

/** 운영 설정(MongoConfig)의 이름 규칙으로 저장 문서 모양과 인덱스를 확인한다. */
class ChatMongoMappingUnitTest {

    private val conversions = MongoConfig().mongoCustomConversions()
    private val context: MongoMappingContext = MongoConfig().mongoMappingContext(conversions).apply {
        setInitialEntitySet(
            setOf(MongoChatMessage::class.java, MongoChatRoom::class.java, MongoChatRoomMembership::class.java),
        )
        afterPropertiesSet()
    }
    private val converter = MappingMongoConverter(NoOpDbRefResolver.INSTANCE, context).apply {
        setTypeMapper(DefaultMongoTypeMapper(null))
        setCustomConversions(conversions)
        afterPropertiesSet()
    }

    @Test
    @DisplayName("메시지 문서를 snake_case 로 쓰고 같은 메시지로 읽는다")
    fun mapsMessage() {
        val message = ChatMessage.rehydrate(MESSAGE_ID, ROOM_ID, "w-1", "hi", INSTANT)
        val document = Document()

        converter.write(MongoChatMessage.fromDomain(message), document)

        assertThat(document).isEqualTo(
            Document("_id", ObjectId(MESSAGE_ID)).append("room_id", ObjectId(ROOM_ID)).append("writer_id", "w-1")
                .append("content", "hi").append("deleted", false).append("created_at", Date.from(INSTANT)),
        )
        assertThat(converter.read(MongoChatMessage::class.java, document).toDomain())
            .usingRecursiveComparison().isEqualTo(message)
    }

    @Test
    @DisplayName("본문이 없는 삭제 표식도 읽는다")
    fun readsTombstone() {
        val document = Document("_id", ObjectId(MESSAGE_ID)).append("room_id", ObjectId(ROOM_ID)).append("deleted", true)
            .append("deleted_at", Date.from(INSTANT))

        val tombstone = converter.read(MongoChatMessage::class.java, document)

        assertThat(tombstone.deleted).isTrue()
        assertThat(tombstone.content).isNull()
        assertThat(tombstone.writerId).isNull()
        assertThat(tombstone.deletedAt).isEqualTo(INSTANT)
    }

    @Test
    @DisplayName("방 문서를 snake_case 로 쓰고 같은 방으로 읽는다")
    fun mapsRoom() {
        val room = ChatRoom.rehydrate(
            ROOM_ID, "u-1", "제목", "설명", ChatRoomCategory.FREE, setOf("u-1"), 3L, 10L, AT,
        )
        val document = Document()

        converter.write(MongoChatRoom.fromDomain(room), document)

        assertThat(document).isEqualTo(
            Document("_id", ObjectId(ROOM_ID)).append("host_id", "u-1").append("title", "제목").append("description", "설명")
                .append("category", "FREE").append("member_ids", listOf("u-1")).append("msg_cnt", 3L)
                .append("last_msg_seq", 10L).append("popularity", 3L).append("deleted", false)
                .append("created_at", Date.from(INSTANT)),
        )
        assertThat(converter.read(MongoChatRoom::class.java, document).toDomain())
            .usingRecursiveComparison().isEqualTo(room)
    }

    @Test
    @DisplayName("필드가 빠진 방 문서는 방장만 있는 빈 방으로 읽는다")
    fun readsRoomWithMissingFields() {
        val document = Document("_id", ObjectId(ROOM_ID)).append("host_id", "u-1").append("title", "제목")
            .append("description", "설명").append("category", "FREE").append("created_at", Date.from(INSTANT))

        val room = converter.read(MongoChatRoom::class.java, document)

        assertThat(room.deleted).isFalse()
        assertThat(room.cleanupPending as Boolean?).isNull()
        assertThat(room.popularity).isZero()
        assertThat(room.toDomain().memberIds).containsExactly("u-1")
        assertThat(room.toDomain().msgCnt).isZero()
        assertThat(room.toDomain().lastMsgSeq).isZero()
    }

    @Test
    @DisplayName("멤버십 문서는 방|사용자를 ID 로 쓰고 읽음 위치가 없어도 읽는다")
    fun mapsMembership() {
        val document = Document()

        converter.write(MongoChatRoomMembership.ofReadActivity(ROOM_ID, "u-1", 5L), document)

        assertThat(document).isEqualTo(
            Document("_id", "$ROOM_ID|u-1").append("room_id", ObjectId(ROOM_ID)).append("member_id", "u-1")
                .append("last_msg_read_seq", 5L),
        )
        document.remove("last_msg_read_seq")
        val membership = converter.read(MongoChatRoomMembership::class.java, document)
        assertThat(membership.memberId).isEqualTo("u-1")
        assertThat(membership.lastMsgReadSeq as Long?).isNull()
    }

    @Test
    @DisplayName("인덱스 이름, 키, 중복 방지 조건을 유지한다")
    fun keepsIndexes() {
        assertThat(indexes(MongoChatMessage::class.java)).containsExactlyInAnyOrder(
            """idx_room_created_id {"room_id": 1, "created_at": -1, "_id": -1} unique=false partial={"deleted": false}""",
        )
        assertThat(indexes(MongoChatRoom::class.java)).containsExactlyInAnyOrder(
            """idx_category_popularity {"category": 1, "popularity": -1, "_id": -1} unique=false partial={"deleted": false}""",
            """title {"title": 1} unique=true partial={"deleted": false}""",
            """cleanup_pending {"cleanup_pending": 1} unique=false partial={"cleanup_pending": true}""",
        )
        assertThat(indexes(MongoChatRoomMembership::class.java)).containsExactlyInAnyOrder(
            """unique_keys {"room_id": 1, "member_id": 1} unique=true partial=null""",
            """my_rooms {"member_id": 1, "_id": -1} unique=false partial=null""",
        )
    }

    private fun indexes(type: Class<*>): List<String> =
        MongoPersistentEntityIndexResolver(context).resolveIndexFor(type).map {
            val options = it.indexOptions
            val partial = (options["partialFilterExpression"] as Document?)?.toJson()
            "${options.getString("name")} ${it.indexKeys.toJson()} unique=${options.getBoolean("unique", false)} partial=$partial"
        }

    private companion object {
        const val ROOM_ID = "000000000000000000000001"
        const val MESSAGE_ID = "100000000000000000000001"
        val AT: LocalDateTime = LocalDateTime.of(2026, 1, 1, 10, 0)
        val INSTANT: Instant = Instant.parse("2026-01-01T01:00:00Z")
    }
}
