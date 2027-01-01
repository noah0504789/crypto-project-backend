package org.example.chat.chatmessage.adapter.out.persistence

import org.bson.types.ObjectId
import org.springframework.data.mongodb.repository.MongoRepository

interface MongoChatMessageRepository :
    MongoRepository<MongoChatMessage, ObjectId>,
    MongoChatMessageRepositoryCustom
