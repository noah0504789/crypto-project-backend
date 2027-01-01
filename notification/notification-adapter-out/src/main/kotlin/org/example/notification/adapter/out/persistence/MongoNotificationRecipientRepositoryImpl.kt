package org.example.notification.adapter.out.persistence

import org.bson.types.ObjectId
import org.example.notification.infra.properties.NotificationPersistenceProperties
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.data.domain.Sort
import org.springframework.data.mongodb.core.BulkOperations
import org.springframework.data.mongodb.core.MongoTemplate
import org.springframework.data.mongodb.core.query.Criteria
import org.springframework.data.mongodb.core.query.Query
import org.springframework.data.mongodb.core.query.Update
import org.springframework.stereotype.Repository
import java.time.Instant
import java.util.UUID

@Repository
class MongoNotificationRecipientRepositoryImpl(
    @Qualifier("primaryMongoTemplate") private val primaryMongoTemplate: MongoTemplate,
    @Qualifier("secondaryMongoTemplate") private val secondaryMongoTemplate: MongoTemplate,
    persistenceProperties: NotificationPersistenceProperties,
) : MongoNotificationRecipientRepository {

    private val batchSize = persistenceProperties.batchSize

    override fun listLatest(receiverId: UUID?, limit: Int): List<MongoNotificationRecipient> {
        if (receiverId == null || limit <= 0) return emptyList()

        val query = Query(Criteria.where("receiverId").`is`(receiverId)).with(LATEST_FIRST).limit(limit)

        return primaryMongoTemplate.find(query, MongoNotificationRecipient::class.java)
    }

    override fun listHistoricalBefore(
        receiverId: UUID?,
        lastId: ObjectId?,
        lastDeliveredAt: Instant?,
        limit: Int,
    ): List<MongoNotificationRecipient> {
        if (receiverId == null || lastId == null || lastDeliveredAt == null || limit <= 0) return emptyList()

        val base = Criteria.where("receiverId").`is`(receiverId)
        val cursor = Criteria().orOperator(
            Criteria.where("deliveredAt").lt(lastDeliveredAt),
            Criteria().andOperator(
                Criteria.where("deliveredAt").`is`(lastDeliveredAt),
                Criteria.where("_id").lt(lastId),
            ),
        )
        val query = Query(Criteria().andOperator(base, cursor)).with(LATEST_FIRST).limit(limit)

        return secondaryMongoTemplate.find(query, MongoNotificationRecipient::class.java)
    }

    override fun saveAllBulk(recipients: List<MongoNotificationRecipient>?) {
        recipients.orEmpty().chunked(batchSize).forEach { batch ->
            val operations = primaryMongoTemplate.bulkOps(
                BulkOperations.BulkMode.UNORDERED,
                MongoNotificationRecipient::class.java,
            )
            batch.forEach { operations.upsert(naturalKey(it), insertOnly(it)) }
            operations.execute()
        }
    }

    override fun markAsRead(notificationId: ObjectId?, receiverId: UUID?, readAt: Instant?): Long {
        if (notificationId == null || receiverId == null || readAt == null) return 0

        val query = Query(
            Criteria.where("notificationId").`is`(notificationId)
                .and("receiverId").`is`(receiverId)
                .and("read").`is`(false),
        )
        val update = Update()
            .set("read", true)
            .set("readAt", readAt)

        return primaryMongoTemplate.updateFirst(query, update, MongoNotificationRecipient::class.java).modifiedCount
    }

    private fun naturalKey(recipient: MongoNotificationRecipient): Query = Query(
        Criteria.where("notificationId").`is`(recipient.notificationId)
            .and("receiverId").`is`(recipient.receiverId),
    )

    private fun insertOnly(recipient: MongoNotificationRecipient): Update = Update()
        .setOnInsert("_id", recipient.id)
        .setOnInsert("notificationId", recipient.notificationId)
        .setOnInsert("receiverId", recipient.receiverId)
        .setOnInsert("read", recipient.read)
        .setOnInsert("readAt", recipient.readAt)
        .setOnInsert("deliveredAt", recipient.deliveredAt)

    private companion object {
        private val LATEST_FIRST: Sort = Sort.by(Sort.Direction.DESC, "deliveredAt", "_id")
    }
}
