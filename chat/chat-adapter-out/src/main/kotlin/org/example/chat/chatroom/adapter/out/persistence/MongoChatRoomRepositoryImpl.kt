package org.example.chat.chatroom.adapter.out.persistence

import org.bson.Document
import org.bson.types.ObjectId
import org.example.chat.chatroom.domain.model.ChatRoomCategory
import org.example.chat.infra.properties.ChatCacheRepairProperties
import org.example.common.time.Clock
import org.example.common.time.ServiceTimeConverter
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.data.domain.Sort
import org.springframework.data.mongodb.MongoExpression
import org.springframework.data.mongodb.core.BulkOperations
import org.springframework.data.mongodb.core.FindAndModifyOptions
import org.springframework.data.mongodb.core.MongoTemplate
import org.springframework.data.mongodb.core.aggregation.AggregationUpdate
import org.springframework.data.mongodb.core.aggregation.ArithmeticOperators
import org.springframework.data.mongodb.core.aggregation.ConditionalOperators
import org.springframework.data.mongodb.core.query.Criteria
import org.springframework.data.mongodb.core.query.Query
import org.springframework.data.mongodb.core.query.Update
import org.springframework.data.mongodb.core.query.UpdateDefinition
import org.springframework.stereotype.Repository
import java.time.Instant
import java.util.Date
import java.util.Optional

@Repository
class MongoChatRoomRepositoryImpl(
    @Qualifier("primaryMongoTemplate") private val primaryMongoTemplate: MongoTemplate,
    @Qualifier("secondaryMongoTemplate") private val secondaryMongoTemplate: MongoTemplate,
    private val clock: Clock,
    private val repairProperties: ChatCacheRepairProperties,
) : MongoChatRoomRepositoryCustom {

    override fun findByIdAndDeletedFalseFromPrimary(id: ObjectId): Optional<MongoChatRoom> {
        val query = Query(openRoom(id)).maxTime(repairProperties.queryTimeout)

        return Optional.ofNullable(primaryMongoTemplate.findOne(query, MongoChatRoom::class.java))
    }

    override fun findByIdAndDeletedFalseFromSecondary(id: ObjectId?): Optional<MongoChatRoom> {
        if (id == null) {
            return Optional.empty()
        }

        return Optional.ofNullable(secondaryMongoTemplate.findOne(Query(openRoom(id)), MongoChatRoom::class.java))
    }

    override fun listByIdsAndDeletedFalse(ids: List<ObjectId>): List<MongoChatRoom> {
        if (ids.isEmpty()) {
            return emptyList()
        }

        val query = Query(Criteria.where("_id").`in`(ids).and("deleted").`is`(false))
            .maxTime(repairProperties.queryTimeout)

        return primaryMongoTemplate.find(query, MongoChatRoom::class.java)
    }

    override fun listPopularRooms(category: ChatRoomCategory, offset: Int, limit: Int): List<MongoChatRoom> {
        val query = Query(openRoomsOf(category))
            .with(POPULAR_FIRST)
            .skip(offset.toLong())
            .limit(limit)
            .withHint(POPULARITY_INDEX)
            .maxTime(repairProperties.queryTimeout)

        return primaryMongoTemplate.find(query, MongoChatRoom::class.java)
    }

    override fun listPopularRoomsAfter(
        category: ChatRoomCategory,
        lastRoomId: String,
        lastPopularity: Long,
        limit: Int,
    ): List<MongoChatRoom> {
        val tieBreaker = Criteria().andOperator(
            Criteria.where("popularity").`is`(lastPopularity),
            Criteria.where("_id").lt(ObjectId(lastRoomId)),
        )
        val cursor = Criteria().orOperator(Criteria.where("popularity").lt(lastPopularity), tieBreaker)

        val query = Query(Criteria().andOperator(openRoomsOf(category), cursor))
            .with(POPULAR_FIRST)
            .limit(limit)
            .withHint(POPULARITY_INDEX)
            .maxTime(repairProperties.queryTimeout)

        return secondaryMongoTemplate.find(query, MongoChatRoom::class.java)
    }

    override fun incrementRoomField(roomId: ObjectId, field: String, delta: Int) {
        val query = Query(Criteria.where("_id").`is`(roomId))

        primaryMongoTemplate.updateFirst(query, Update().inc(field, delta), MongoChatRoom::class.java)
    }

    override fun updateMessageState(
        roomId: ObjectId,
        count: Int,
        lastMessageCreatedAt: Instant,
    ): Optional<MongoChatRoom> {
        val currentMessageSequence = ConditionalOperators
            .ifNull(LAST_MESSAGE_SEQUENCE_FIELD)
            .thenValueOf(ConditionalOperators.ifNull(MSG_COUNT_FIELD).then(0))
        val nextMessageSequence = ArithmeticOperators
            .valueOf(currentMessageSequence)
            .add(count)
        val nextMessageCount = ArithmeticOperators
            .valueOf(ConditionalOperators.ifNull(MSG_COUNT_FIELD).then(0))
            .add(count)

        val update = AggregationUpdate.update()
            .set(LAST_MESSAGE_SEQUENCE_FIELD).toValue(nextMessageSequence)
            .set(MSG_COUNT_FIELD).toValue(nextMessageCount)
            .set(LAST_MESSAGE_CREATED_AT_FIELD).toValue(
                MongoExpression.create("{ \$max: [ '\$$LAST_MESSAGE_CREATED_AT_FIELD', ?0 ] }", lastMessageCreatedAt),
            )

        return findAndModify(Query(Criteria.where("_id").`is`(roomId)), update)
    }

    override fun updateRoomAndReturn(roomId: ObjectId, updates: Map<String, Any>): Optional<MongoChatRoom> {
        val update = Update()
        updates.forEach { (field, value) -> update.set(field, value) }

        return findAndModify(Query(Criteria.where("_id").`is`(roomId)), update)
    }

    override fun addMemberToOpenRoom(roomId: ObjectId, userId: String): Boolean {
        val update = Update().addToSet("memberIds", userId)

        return primaryMongoTemplate.updateFirst(Query(openRoom(roomId)), update, MongoChatRoom::class.java)
            .matchedCount > 0
    }

    /**
     * 열려 있고 요청자가 참여 중인 방에서만 요청자를 빼고, 남은 참여자가 없으면 같은 연산에서 방을 닫는다.
     * 방 문서 하나에 대한 원자 연산이라 트랜잭션 없이도 마지막 두 명의 동시 퇴장에서 방은 한 번만 닫히고,
     * 폐쇄와 참여(addMemberToOpenRoom)가 겹치면 먼저 반영된 쪽이 이긴다.
     */
    override fun removeMemberAndCloseIfEmpty(roomId: ObjectId, userId: String): Optional<MongoChatRoom> {
        val query = Query(openRoom(roomId).and("memberIds").`is`(userId))

        val remaining = "{ \$filter: { input: '\$$MEMBER_IDS_FIELD', cond: { \$ne: ['\$\$this', ?0] } } }"
        val empty = "{ \$eq: [ { \$size: $remaining }, 0 ] }"
        val now = Date.from(ServiceTimeConverter.toInstant(clock.nowLocalDateTime()))
        val update = AggregationUpdate.update()
            .set(MEMBER_IDS_FIELD).toValue(MongoExpression.create(remaining, userId))
            .set(DELETED_FIELD).toValue(MongoExpression.create(empty, userId))
            .set(DELETED_AT_FIELD).toValue(
                MongoExpression.create("{ \$cond: [ $empty, ?1, '\$$DELETED_AT_FIELD' ] }", userId, now),
            )
            .set(CLEANUP_PENDING_FIELD).toValue(
                MongoExpression.create("{ \$cond: [ $empty, true, '\$$CLEANUP_PENDING_FIELD' ] }", userId),
            )

        return findAndModify(query, update)
    }

    override fun close(roomId: ObjectId): Boolean {
        val update = Update()
            .set("deleted", true)
            .set("deletedAt", clock.nowLocalDateTime())
            .set("cleanupPending", true)

        return primaryMongoTemplate.updateFirst(Query(openRoom(roomId)), update, MongoChatRoom::class.java)
            .modifiedCount > 0
    }

    override fun findIdsPendingCleanup(limit: Int): List<ObjectId> {
        val query = Query(Criteria.where(DELETED_FIELD).`is`(true).and(CLEANUP_PENDING_FIELD).`is`(true))
            .with(Sort.by(Sort.Direction.ASC, DELETED_AT_FIELD))
            .limit(limit)
        query.fields().include("_id")

        return primaryMongoTemplate
            .find(query, Document::class.java, primaryMongoTemplate.getCollectionName(MongoChatRoom::class.java))
            .map { it.getObjectId("_id") }
    }

    override fun clearCleanupPending(roomId: ObjectId) {
        val query = Query(Criteria.where("_id").`is`(roomId).and("deleted").`is`(true))

        primaryMongoTemplate.updateFirst(query, Update().unset("cleanupPending"), MongoChatRoom::class.java)
    }

    override fun listAllByCategory(category: ChatRoomCategory): List<MongoChatRoom> =
        secondaryMongoTemplate.find(
            Query(openRoomsOf(category)).withHint(POPULARITY_INDEX),
            MongoChatRoom::class.java,
        )

    override fun bulkUpdatePopularity(roomIdToPopularity: Map<String, Long>) {
        if (roomIdToPopularity.isEmpty()) {
            return
        }

        val bulkOps = primaryMongoTemplate.bulkOps(BulkOperations.BulkMode.UNORDERED, MongoChatRoom::class.java)
        roomIdToPopularity.forEach { (roomId, popularity) ->
            bulkOps.updateOne(
                Query(Criteria.where("_id").`is`(ObjectId(roomId))),
                Update().set("popularity", popularity),
            )
        }

        bulkOps.execute()
    }

    private fun findAndModify(query: Query, update: UpdateDefinition): Optional<MongoChatRoom> = Optional.ofNullable(
        primaryMongoTemplate.findAndModify(
            query,
            update,
            FindAndModifyOptions.options().returnNew(true),
            MongoChatRoom::class.java,
        ),
    )

    private fun openRoom(id: ObjectId): Criteria = Criteria.where("_id").`is`(id).and("deleted").`is`(false)

    private fun openRoomsOf(category: ChatRoomCategory): Criteria =
        Criteria.where("category").`is`(category).and("deleted").`is`(false)

    private companion object {

        const val MSG_COUNT_FIELD = "msg_cnt"
        const val LAST_MESSAGE_SEQUENCE_FIELD = "last_msg_seq"
        const val LAST_MESSAGE_CREATED_AT_FIELD = "last_msg_created_at"
        const val MEMBER_IDS_FIELD = "member_ids"
        const val DELETED_FIELD = "deleted"
        const val DELETED_AT_FIELD = "deleted_at"
        const val CLEANUP_PENDING_FIELD = "cleanup_pending"
        const val POPULARITY_INDEX = "idx_category_popularity"

        val POPULAR_FIRST: Sort = Sort.by(Sort.Order.desc("popularity"), Sort.Order.desc("_id"))
    }
}
