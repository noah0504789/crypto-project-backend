package org.example.chat.chatroom.adapter.out.persistence

import org.bson.types.ObjectId
import org.springframework.data.annotation.Id
import org.springframework.data.mongodb.core.index.CompoundIndex
import org.springframework.data.mongodb.core.index.CompoundIndexes
import org.springframework.data.mongodb.core.mapping.Document

@Document("chat_room_membership")
@CompoundIndexes(
    CompoundIndex(name = "unique_keys", def = """{"room_id": 1, "member_id": 1}""", unique = true),
    CompoundIndex(name = "my_rooms", def = """{"member_id": 1, "_id": -1}"""),
)
class MongoChatRoomMembership(
    @field:Id val id: String,
    val roomId: ObjectId,
    val memberId: String,
    val lastMsgReadSeq: Long?,
) {

    override fun toString(): String =
        "MongoChatRoomMembership(id=$id, roomId=$roomId, memberId=$memberId, lastMsgReadSeq=$lastMsgReadSeq)"

    companion object {

        @JvmStatic
        fun ofReadActivity(roomId: String, memberId: String, lastMsgReadSeq: Long?): MongoChatRoomMembership =
            MongoChatRoomMembership(generateId(roomId, memberId), ObjectId(roomId), memberId, lastMsgReadSeq)

        @JvmStatic
        fun generateId(roomId: String?, memberId: String): String = "$roomId|$memberId"
    }
}
