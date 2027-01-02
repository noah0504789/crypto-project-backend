package org.example.chat.chatroom.adapter.out.persistence

import org.bson.types.ObjectId
import org.example.chat.chatroom.domain.model.ChatRoom
import org.example.chat.chatroom.domain.model.ChatRoomCategory
import org.springframework.data.mongodb.core.index.CompoundIndex
import org.springframework.data.mongodb.core.index.Indexed
import org.springframework.data.mongodb.core.mapping.Document
import org.springframework.data.mongodb.core.mapping.MongoId
import java.time.Instant
import java.time.LocalDateTime
import kotlin.math.roundToLong

@Document("chat_room")
@CompoundIndex(
    name = "idx_category_popularity",
    def = """{"category": 1, "popularity": -1, "_id": -1}""",
    partialFilter = "{'deleted': false}",
)
class MongoChatRoom(
    @field:MongoId val id: ObjectId?,
    val hostId: String?,
    @field:Indexed(unique = true, partialFilter = "{'deleted': false}") val title: String?,
    val description: String?,
    val category: ChatRoomCategory?,
    val memberIds: Set<String>? = setOfNotNull(hostId),
    val msgCnt: Long? = 0L,
    val lastMsgSeq: Long? = 0L,
    val lastMsgCreatedAt: Instant? = null,
    // 인기방 정렬 스코어(denormalized). ChatRoom.popularity() 산식의 반올림 값으로,
    // ChatRoomPopularityScheduler가 주기적으로 재계산해 갱신한다(실시간 아님). 정렬/커서는 이 필드로.
    val popularity: Long? = 0L,
    @get:JvmName("isDeleted") val deleted: Boolean = false,
    // 닫혔지만 메시지·멤버십 정리가 남았다는 표시. 방을 닫는 원자 연산이 함께 켜고 정리 스케줄러가 끈다.
    @field:Indexed(partialFilter = "{'cleanup_pending': true}") val cleanupPending: Boolean? = null,
    val createdAt: LocalDateTime?,
    val deletedAt: LocalDateTime? = null,
) {

    fun toDomain(): ChatRoom = ChatRoom.rehydrate(
        id!!.toHexString(),
        hostId,
        title,
        description,
        category,
        memberIds,
        msgCnt,
        lastMsgSeq,
        createdAt,
    )

    fun toDomainWithLatest(
        latestMessageId: String?,
        latestMessage: String?,
        latestMessageCreatedAt: Instant?,
    ): ChatRoom = ChatRoom.rehydrateWithLatest(
        id!!.toHexString(),
        hostId,
        title,
        description,
        category,
        memberIds,
        msgCnt,
        lastMsgSeq,
        latestMessageId.orEmpty(),
        latestMessage.orEmpty(),
        latestMessageCreatedAt,
        createdAt,
    )

    fun toDomainWithNoLatestMessage(): ChatRoom = toDomainWithLatest(null, null, null)

    override fun toString(): String =
        "MongoChatRoom(id=$id, hostId=$hostId, title=$title, description=$description, category=$category, " +
            "memberIds=$memberIds, msgCnt=$msgCnt, lastMsgSeq=$lastMsgSeq, lastMsgCreatedAt=$lastMsgCreatedAt, " +
            "popularity=$popularity, deleted=$deleted, cleanupPending=$cleanupPending, createdAt=$createdAt, " +
            "deletedAt=$deletedAt)"

    companion object {

        @JvmStatic
        fun fromDomain(domain: ChatRoom): MongoChatRoom = MongoChatRoom(
            id = ObjectId(domain.id),
            hostId = domain.hostId,
            title = domain.title,
            description = domain.description,
            category = domain.category,
            memberIds = domain.memberIds,
            msgCnt = domain.msgCnt,
            lastMsgSeq = domain.lastMsgSeq,
            popularity = domain.popularity().roundToLong(),
            createdAt = domain.createdAt,
        )
    }
}
