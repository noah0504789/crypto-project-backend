package org.example.chat.chatroom.adapter.out.persistence;

import java.util.Date;
import org.example.common.time.ServiceTimeConverter;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.example.chat.chatroom.domain.model.ChatRoomCategory;
import org.example.chat.infra.properties.ChatCacheRepairProperties;
import org.example.common.time.Clock;
import org.springframework.data.mongodb.MongoExpression;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.mongodb.core.aggregation.AggregationExpression;
import org.springframework.data.mongodb.core.aggregation.AggregationUpdate;
import org.springframework.data.mongodb.core.aggregation.ArithmeticOperators;
import org.springframework.data.mongodb.core.aggregation.ConditionalOperators;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.BulkOperations;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.time.Instant;

@Repository
public class MongoChatRoomRepositoryImpl implements MongoChatRoomRepositoryCustom {

    private static final String MSG_COUNT_FIELD = "msg_cnt";
    private static final String LAST_MESSAGE_SEQUENCE_FIELD = "last_msg_seq";
    private static final String LAST_MESSAGE_CREATED_AT_FIELD = "last_msg_created_at";
    private static final String MEMBER_IDS_FIELD = "member_ids";
    private static final String DELETED_FIELD = "deleted";
    private static final String DELETED_AT_FIELD = "deleted_at";
    private static final String CLEANUP_PENDING_FIELD = "cleanup_pending";

    private final MongoTemplate primaryMongoTemplate;
    private final MongoTemplate secondaryMongoTemplate;
    private final Clock clock;
    private final ChatCacheRepairProperties repairProperties;

    public MongoChatRoomRepositoryImpl(
            @Qualifier("primaryMongoTemplate") MongoTemplate primaryMongoTemplate,
            @Qualifier("secondaryMongoTemplate") MongoTemplate secondaryMongoTemplate,
            Clock clock,
            ChatCacheRepairProperties repairProperties
    ) {
        this.primaryMongoTemplate = primaryMongoTemplate;
        this.secondaryMongoTemplate = secondaryMongoTemplate;
        this.clock = clock;
        this.repairProperties = repairProperties;
    }

    @Override
    public Optional<MongoChatRoom> findByIdAndDeletedFalseFromPrimary(ObjectId id) {
        Query query = new Query(
                Criteria.where("_id")
                        .is(id)
                        .and("deleted")
                        .is(false)
        ).maxTime(repairProperties.queryTimeout());

        return Optional.ofNullable(primaryMongoTemplate.findOne(query, MongoChatRoom.class));
    }

    @Override
    public Optional<MongoChatRoom> findByIdAndDeletedFalseFromSecondary(ObjectId id) {
        if (id == null) {
            return Optional.empty();
        }

        Query query = new Query(
                Criteria.where("_id")
                        .is(id)
                        .and("deleted")
                        .is(false)
        );

        MongoChatRoom document = secondaryMongoTemplate.findOne(
                query,
                MongoChatRoom.class
        );

        return Optional.ofNullable(document);
    }

    @Override
    public List<MongoChatRoom> listByIdsAndDeletedFalse(List<ObjectId> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }

        Query query = new Query(
                Criteria.where("_id")
                        .in(ids)
                        .and("deleted")
                        .is(false)
        ).maxTime(repairProperties.queryTimeout());

        return primaryMongoTemplate.find(query, MongoChatRoom.class);
    }

    @Override
    public List<MongoChatRoom> listPopularRooms(
            ChatRoomCategory category,
            int offset,
            int limit
    ) {
        Criteria criteria = Criteria.where("category")
                .is(category)
                .and("deleted")
                .is(false);

        Query query = new Query(criteria)
                .with(sortPopularityDesc().and(sortIdDesc()))
                .skip(offset)
                .limit(limit)
                .withHint("idx_category_popularity")
                .maxTime(repairProperties.queryTimeout());

        return primaryMongoTemplate.find(query, MongoChatRoom.class);
    }

    @Override
    public List<MongoChatRoom> listPopularRoomsAfter(
            ChatRoomCategory category,
            String lastRoomId,
            long lastPopularity,
            int limit
    ) {
        Criteria base = Criteria.where("category")
                .is(category)
                .and("deleted")
                .is(false);

        Criteria tieBreaker = new Criteria().andOperator(
                Criteria.where("popularity").is(lastPopularity),
                Criteria.where("_id").lt(new ObjectId(lastRoomId))
        );

        Criteria cursor = new Criteria().orOperator(
                Criteria.where("popularity").lt(lastPopularity),
                tieBreaker
        );

        Query query = new Query(new Criteria().andOperator(base, cursor))
                .with(sortPopularityDesc().and(sortIdDesc()))
                .limit(limit)
                .withHint("idx_category_popularity")
                .maxTime(repairProperties.queryTimeout());

        return secondaryMongoTemplate.find(query, MongoChatRoom.class);
    }

    @Override
    public void incrementRoomField(
            ObjectId roomId,
            String field,
            Integer delta
    ) {
        Query query = new Query(Criteria.where("_id").is(roomId));
        Update update = new Update().inc(field, delta);

        primaryMongoTemplate.updateFirst(
                query,
                update,
                MongoChatRoom.class
        );
    }

    @Override
    public Optional<MongoChatRoom> updateMessageState(
            ObjectId roomId,
            int count,
            Instant lastMessageCreatedAt
    ) {
        Query query = new Query(Criteria.where("_id").is(roomId));
        AggregationExpression currentMessageSequence = ConditionalOperators
                .ifNull(LAST_MESSAGE_SEQUENCE_FIELD)
                .thenValueOf(ConditionalOperators.ifNull(MSG_COUNT_FIELD).then(0));
        AggregationExpression nextMessageSequence = ArithmeticOperators
                .valueOf(currentMessageSequence)
                .add(count);
        AggregationExpression nextMessageCount = ArithmeticOperators
                .valueOf(ConditionalOperators.ifNull(MSG_COUNT_FIELD).then(0))
                .add(count);

        AggregationUpdate update = AggregationUpdate.update()
                .set(LAST_MESSAGE_SEQUENCE_FIELD)
                .toValue(nextMessageSequence)
                .set(MSG_COUNT_FIELD)
                .toValue(nextMessageCount)
                .set(LAST_MESSAGE_CREATED_AT_FIELD)
                .toValue(MongoExpression.create(
                        "{ $max: [ '$last_msg_created_at', ?0 ] }",
                        lastMessageCreatedAt
                ));

        return Optional.ofNullable(primaryMongoTemplate.findAndModify(
                query,
                update,
                FindAndModifyOptions.options().returnNew(true),
                MongoChatRoom.class
        ));
    }

    @Override
    public Optional<MongoChatRoom> updateRoomAndReturn(
            ObjectId roomId,
            Map<String, Object> updates
    ) {
        Criteria criteria = Criteria.where("_id").is(roomId);
        Query query = new Query(criteria);

        Update update = new Update();
        updates.forEach(update::set);

        FindAndModifyOptions opts = FindAndModifyOptions.options()
                .returnNew(true);

        return Optional.ofNullable(
                primaryMongoTemplate.findAndModify(
                        query,
                        update,
                        opts,
                        MongoChatRoom.class
                )
        );
    }

    @Override
    public boolean addMemberToOpenRoom(ObjectId roomId, String userId) {
        Query query = new Query(Criteria.where("_id").is(roomId).and("deleted").is(false));
        Update update = new Update().addToSet("memberIds", userId);

        return primaryMongoTemplate.updateFirst(query, update, MongoChatRoom.class).getMatchedCount() > 0;
    }

    /**
     * 열려 있고 요청자가 참여 중인 방에서만 요청자를 빼고, 남은 참여자가 없으면 같은 연산에서 방을 닫는다.
     * 방 문서 하나에 대한 원자 연산이라 트랜잭션 없이도 마지막 두 명의 동시 퇴장에서 방은 한 번만 닫히고,
     * 폐쇄와 참여(addMemberToOpenRoom)가 겹치면 먼저 반영된 쪽이 이긴다.
     */
    @Override
    public Optional<MongoChatRoom> removeMemberAndCloseIfEmpty(ObjectId roomId, String userId) {
        Query query = new Query(Criteria.where("_id").is(roomId)
                .and("deleted").is(false)
                .and("memberIds").is(userId));
        String remaining = "{ $filter: { input: '$" + MEMBER_IDS_FIELD + "', cond: { $ne: ['$$this', ?0] } } }";
        String empty = "{ $eq: [ { $size: " + remaining + " }, 0 ] }";
        Date now = Date.from(ServiceTimeConverter.toInstant(clock.nowLocalDateTime()));

        AggregationUpdate update = AggregationUpdate.update()
                .set(MEMBER_IDS_FIELD).toValue(MongoExpression.create(remaining, userId))
                .set(DELETED_FIELD).toValue(MongoExpression.create(empty, userId))
                .set(DELETED_AT_FIELD).toValue(MongoExpression.create(
                        "{ $cond: [ " + empty + ", ?1, '$" + DELETED_AT_FIELD + "' ] }", userId, now))
                .set(CLEANUP_PENDING_FIELD).toValue(MongoExpression.create(
                        "{ $cond: [ " + empty + ", true, '$" + CLEANUP_PENDING_FIELD + "' ] }", userId));

        return Optional.ofNullable(primaryMongoTemplate.findAndModify(
                query,
                update,
                FindAndModifyOptions.options().returnNew(true),
                MongoChatRoom.class
        ));
    }

    @Override
    public boolean close(ObjectId roomId) {
        Query query = new Query(Criteria.where("_id").is(roomId).and("deleted").is(false));
        Update update = new Update()
                .set("deleted", true)
                .set("deletedAt", clock.nowLocalDateTime())
                .set("cleanupPending", true);

        return primaryMongoTemplate.updateFirst(query, update, MongoChatRoom.class).getModifiedCount() > 0;
    }

    @Override
    public List<ObjectId> findIdsPendingCleanup(int limit) {
        Query query = new Query(Criteria.where(DELETED_FIELD).is(true).and(CLEANUP_PENDING_FIELD).is(true))
                .with(Sort.by(Sort.Direction.ASC, DELETED_AT_FIELD))
                .limit(limit);
        query.fields().include("_id");

        return primaryMongoTemplate.find(query, Document.class, primaryMongoTemplate.getCollectionName(MongoChatRoom.class)).stream()
                .map(document -> document.getObjectId("_id"))
                .toList();
    }

    @Override
    public void clearCleanupPending(ObjectId roomId) {
        Query query = new Query(Criteria.where("_id").is(roomId).and("deleted").is(true));
        Update update = new Update().unset("cleanupPending");

        primaryMongoTemplate.updateFirst(query, update, MongoChatRoom.class);
    }

    @Override
    public List<MongoChatRoom> listAllByCategory(ChatRoomCategory category) {
        Query query = new Query(
                Criteria.where("category").is(category).and("deleted").is(false)
        ).withHint("idx_category_popularity");

        return secondaryMongoTemplate.find(query, MongoChatRoom.class);
    }

    @Override
    public void bulkUpdatePopularity(Map<String, Long> roomIdToPopularity) {
        if (roomIdToPopularity.isEmpty()) {
            return;
        }

        BulkOperations bulkOps = primaryMongoTemplate.bulkOps(BulkOperations.BulkMode.UNORDERED, MongoChatRoom.class);

        roomIdToPopularity.forEach((roomId, popularity) ->
                bulkOps.updateOne(
                        new Query(Criteria.where("_id").is(new ObjectId(roomId))),
                        new Update().set("popularity", popularity)
                )
        );

        bulkOps.execute();
    }

    private Sort sortIdDesc() {
        return Sort.by(Sort.Direction.DESC, "_id");
    }

    private Sort sortPopularityDesc() {
        return Sort.by(Sort.Direction.DESC, "popularity");
    }
}
