package org.example.notification.adapter.out.persistence

import org.bson.types.ObjectId
import org.springframework.data.mongodb.repository.MongoRepository

interface MongoNotificationRepository : MongoRepository<MongoNotification, ObjectId> {

    fun findByIdInAndDeletedFalse(ids: Set<ObjectId>): List<MongoNotification>
}
