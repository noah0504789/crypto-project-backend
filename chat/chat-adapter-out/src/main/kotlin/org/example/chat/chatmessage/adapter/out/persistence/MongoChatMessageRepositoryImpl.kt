package org.example.chat.chatmessage.adapter.out.persistence

import org.bson.types.ObjectId
import org.example.chat.infra.properties.ChatCacheRepairProperties
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.data.domain.Sort
import org.springframework.data.mongodb.core.BulkOperations
import org.springframework.data.mongodb.core.FindAndModifyOptions
import org.springframework.data.mongodb.core.MongoTemplate
import org.springframework.data.mongodb.core.aggregation.Aggregation
import org.springframework.data.mongodb.core.aggregation.AggregationOptions
import org.springframework.data.mongodb.core.query.Criteria
import org.springframework.data.mongodb.core.query.Query
import org.springframework.data.mongodb.core.query.Update
import org.springframework.stereotype.Repository
import java.time.Instant
import java.util.Optional

@Repository
class MongoChatMessageRepositoryImpl(
    @Qualifier("primaryMongoTemplate") private val primaryMongoTemplate: MongoTemplate,
    @Qualifier("secondaryMongoTemplate") private val secondaryMongoTemplate: MongoTemplate,
    private val repairProperties: ChatCacheRepairProperties,
) : MongoChatMessageRepositoryCustom {

    override fun findLatestByRoomIdFromPrimary(roomId: ObjectId): Optional<MongoChatMessage> =
        Optional.ofNullable(listLatestMessages(roomId, 1).firstOrNull())

    override fun listLatestMessages(roomId: ObjectId, limit: Int): List<MongoChatMessage> {
        val query = Query(openMessagesOf(roomId))
            .with(LATEST_FIRST)
            .limit(limit)
            .maxTime(repairProperties.queryTimeout)

        return primaryMongoTemplate.find(query, MongoChatMessage::class.java)
    }

    override fun findLatestMessageExcluding(roomId: String, excludedMsgId: String): Optional<MongoChatMessage> {
        val query = Query()
            .addCriteria(Criteria.where("roomId").`is`(ObjectId(roomId)))
            .addCriteria(Criteria.where("_id").ne(ObjectId(excludedMsgId)))
            .addCriteria(Criteria.where("deleted").`is`(false))
            .with(LATEST_FIRST)
            .limit(1)

        return Optional.ofNullable(primaryMongoTemplate.findOne(query, MongoChatMessage::class.java))
    }

    override fun findLatestByRoomIdFromSecondary(roomId: ObjectId?): Optional<MongoChatMessage> {
        if (roomId == null) {
            return Optional.empty()
        }

        val query = Query(openMessagesOf(roomId)).with(LATEST_FIRST).limit(1)

        return Optional.ofNullable(secondaryMongoTemplate.findOne(query, MongoChatMessage::class.java))
    }

    override fun listLatestMessagesByRoomIds(roomIds: List<ObjectId>?): List<MongoChatMessage> =
        listLatestMessagesByRoomIds(roomIds, primaryMongoTemplate)

    override fun listLatestMessagesByRoomIdsFromSecondary(roomIds: List<ObjectId>?): List<MongoChatMessage> =
        listLatestMessagesByRoomIds(roomIds, secondaryMongoTemplate)

    override fun insertIfAbsent(messages: List<MongoChatMessage>): Set<ObjectId> {
        if (messages.isEmpty()) {
            return emptySet()
        }

        // 조회 후 삽입하면 그 사이 삭제 표식이 끼어들 수 있어, _id 로만 매칭하고 없을 때만 채운다.
        val bulk = primaryMongoTemplate.bulkOps(BulkOperations.BulkMode.UNORDERED, MongoChatMessage::class.java)
        messages.forEach {
            val update = Update()
                .setOnInsert("roomId", it.roomId)
                .setOnInsert("writerId", it.writerId)
                .setOnInsert("content", it.content)
                .setOnInsert("deleted", false)
                .setOnInsert("createdAt", it.createdAt)
            bulk.upsert(Query(Criteria.where("_id").`is`(it.id)), update)
        }

        return bulk.execute().upserts.map { it.id.asObjectId().value }.toSet()
    }

    override fun listMessagesBefore(
        roomId: ObjectId,
        lastMsgId: ObjectId,
        lastCreatedAt: Instant,
        limit: Int,
    ): List<MongoChatMessage> {
        val tieBreak = Criteria().andOperator(
            Criteria.where("createdAt").`is`(lastCreatedAt),
            Criteria.where("_id").lt(lastMsgId),
        )
        val cursor = Criteria().orOperator(Criteria.where("createdAt").lt(lastCreatedAt), tieBreak)

        val query = Query(Criteria().andOperator(openMessagesOf(roomId), cursor))
            .with(LATEST_FIRST)
            .limit(limit)
            .maxTime(repairProperties.queryTimeout)

        return secondaryMongoTemplate.find(query, MongoChatMessage::class.java)
    }

    override fun softDeleteByRoomId(roomId: ObjectId) {
        val query = Query(Criteria.where("roomId").`is`(roomId))
        val update = Update()
            .set("deleted", true)
            .set("deletedAt", Instant.now())

        primaryMongoTemplate.updateMulti(query, update, MongoChatMessage::class.java)
    }

    override fun markDeleted(id: ObjectId, roomId: ObjectId, now: Instant): Optional<MongoChatMessage> {
        // 방 ID 까지 조건에 넣어 다른 방의 같은 ID 는 바꾸지 않는다(upsert 가 _id 중복으로 실패한다).
        val query = Query(Criteria.where("_id").`is`(id).and("roomId").`is`(roomId))
        val update = Update()
            .set("deleted", true)
            .set("deletedAt", now)
            .unset("content")
            .unset("writerId")

        return Optional.ofNullable(
            primaryMongoTemplate.findAndModify(
                query,
                update,
                FindAndModifyOptions.options().upsert(true).returnNew(false),
                MongoChatMessage::class.java,
            ),
        )
    }

    private fun listLatestMessagesByRoomIds(
        roomIds: List<ObjectId>?,
        mongoTemplate: MongoTemplate,
    ): List<MongoChatMessage> {
        if (roomIds.isNullOrEmpty()) {
            return emptyList()
        }

        val aggregation = Aggregation.newAggregation(
            Aggregation.match(Criteria.where("roomId").`in`(roomIds).and("deleted").`is`(false)),
            Aggregation.sort(
                Sort.by(Sort.Order.asc("roomId"), Sort.Order.desc("createdAt"), Sort.Order.desc("_id")),
            ),
            Aggregation.group("roomId").first(Aggregation.ROOT).`as`("doc"),
            Aggregation.replaceRoot("doc"),
        ).withOptions(AggregationOptions.builder().maxTime(repairProperties.queryTimeout).build())

        return mongoTemplate
            .aggregate(aggregation, MongoChatMessage::class.java, MongoChatMessage::class.java)
            .mappedResults
    }

    private fun openMessagesOf(roomId: ObjectId): Criteria =
        Criteria.where("roomId").`is`(roomId).and("deleted").`is`(false)

    private companion object {

        val LATEST_FIRST: Sort = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("_id"))
    }
}
