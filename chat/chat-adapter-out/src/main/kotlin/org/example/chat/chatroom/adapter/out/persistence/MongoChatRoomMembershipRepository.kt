package org.example.chat.chatroom.adapter.out.persistence

import org.bson.types.ObjectId
import org.springframework.data.mongodb.repository.MongoRepository

interface MongoChatRoomMembershipRepository :
    MongoRepository<MongoChatRoomMembership, String>,
    MongoChatRoomMembershipRepositoryCustom {

    fun deleteByRoomId(roomId: ObjectId)

    fun deleteByRoomIdAndMemberId(roomId: ObjectId, memberId: String)

    fun findAllByRoomId(roomId: ObjectId): List<MongoChatRoomMembership>
}
