package org.example.chat.chatmessage.adapter.out.persistence;

import org.bson.types.ObjectId;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface MongoChatMessageRepository extends MongoRepository<MongoChatMessage, ObjectId>, MongoChatMessageRepositoryCustom {
}
