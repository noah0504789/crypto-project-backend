package org.example.chat.chatroom.adapter.out.persistence

import org.bson.types.ObjectId
import org.springframework.data.mongodb.repository.MongoRepository
import java.util.Optional

interface MongoChatRoomRepository :
    MongoRepository<MongoChatRoom, ObjectId>,
    MongoChatRoomRepositoryCustom {

    fun findByIdAndDeletedFalse(id: ObjectId): Optional<MongoChatRoom>

    fun existsByTitleAndDeletedFalse(title: String): Boolean
}
