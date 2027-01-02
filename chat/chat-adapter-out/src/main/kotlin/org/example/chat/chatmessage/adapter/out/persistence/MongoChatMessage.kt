package org.example.chat.chatmessage.adapter.out.persistence

import org.bson.types.ObjectId
import org.example.chat.chatmessage.domain.model.ChatMessage
import org.springframework.data.mongodb.core.index.CompoundIndex
import org.springframework.data.mongodb.core.mapping.Document
import org.springframework.data.mongodb.core.mapping.MongoId
import java.time.Instant

// 삭제 표식은 본문·작성자·작성 시각이 없다.
@Document("chat_message")
@CompoundIndex(
    name = "idx_room_created_id",
    def = """{"room_id": 1, "created_at": -1, "_id": -1}""",
    partialFilter = "{'deleted': false}",
)
class MongoChatMessage(
    @field:MongoId val id: ObjectId?,
    val roomId: ObjectId,
    val writerId: String?,
    val content: String?,
    @get:JvmName("isDeleted") val deleted: Boolean = false,
    val createdAt: Instant? = Instant.now(),
    val deletedAt: Instant? = null,
) {

    fun toDomain(): ChatMessage =
        ChatMessage.rehydrate(id!!.toHexString(), roomId.toHexString(), writerId!!, content!!, createdAt!!)

    override fun toString(): String =
        "MongoChatMessage(id=$id, roomId=$roomId, writerId=$writerId, content=$content, deleted=$deleted, " +
            "createdAt=$createdAt, deletedAt=$deletedAt)"

    companion object {

        @JvmStatic
        fun fromDomain(domain: ChatMessage): MongoChatMessage = MongoChatMessage(
            id = ObjectId(domain.id),
            roomId = ObjectId(domain.roomId),
            writerId = domain.writerId,
            content = domain.content,
            createdAt = domain.createdAtInstant(),
        )
    }
}
