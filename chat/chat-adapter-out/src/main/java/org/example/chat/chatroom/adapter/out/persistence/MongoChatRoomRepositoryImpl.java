package org.example.chat.chatroom.adapter.out.persistence;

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

    // TODO: Popularity Spec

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
    public void addMember(ObjectId roomId, String userId) {
        Query query = new Query(Criteria.where("_id").is(roomId));
        Update update = new Update().addToSet("memberIds", userId);

        primaryMongoTemplate.updateFirst(
                query,
                update,
                MongoChatRoom.class
        );
    }

    @Override
    public void removeMember(ObjectId roomId, String userId) {
        Query query = new Query(Criteria.where("_id").is(roomId));
        Update update = new Update().pull("memberIds", userId);

        primaryMongoTemplate.updateFirst(
                query,
                update,
                MongoChatRoom.class
        );
    }

    @Override
    public void softDeleteById(ObjectId roomId) {
        Query query = new Query(Criteria.where("_id").is(roomId));

        Update update = new Update()
                .set("deleted", true)
                .set("deletedAt", clock.nowLocalDateTime());

        primaryMongoTemplate.updateFirst(
                query,
                update,
                MongoChatRoom.class
        );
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
