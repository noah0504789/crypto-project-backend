package org.example.chat.chatmessage.adapter.out.persistence;

import org.bson.types.ObjectId;
import org.example.chat.infra.properties.ChatCacheRepairProperties;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.BulkOperations;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.aggregation.AggregationOptions;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Repository
public class MongoChatMessageRepositoryImpl implements MongoChatMessageRepositoryCustom {

    private final MongoTemplate primaryMongoTemplate;
    private final MongoTemplate secondaryMongoTemplate;
    private final ChatCacheRepairProperties repairProperties;

    public MongoChatMessageRepositoryImpl(
            @Qualifier("primaryMongoTemplate") MongoTemplate primaryMongoTemplate,
            @Qualifier("secondaryMongoTemplate") MongoTemplate secondaryMongoTemplate,
            ChatCacheRepairProperties repairProperties
    ) {
        this.primaryMongoTemplate = primaryMongoTemplate;
        this.secondaryMongoTemplate = secondaryMongoTemplate;
        this.repairProperties = repairProperties;
    }

    @Override
    public Optional<MongoChatMessage> findLatestByRoomIdFromPrimary(ObjectId roomId) {
        return listLatestMessages(roomId, 1).stream().findFirst();
    }

    @Override
    public List<MongoChatMessage> listLatestMessages(ObjectId roomId, int limit) {
        Query query = new Query(
                Criteria.where("roomId")
                        .is(roomId)
                        .and("deleted")
                        .is(false)
        )
                .with(Sort.by(
                        Sort.Order.desc("createdAt"),
                        Sort.Order.desc("_id")
                ))
                .limit(limit)
                .maxTime(repairProperties.queryTimeout());

        return primaryMongoTemplate.find(query, MongoChatMessage.class);
    }

    @Override
    public Optional<MongoChatMessage> findLatestMessageExcluding(
            String roomId,
            String excludedMsgId
    ) {
        Query query = new Query();

        query.addCriteria(Criteria.where("roomId").is(new ObjectId(roomId)))
                .addCriteria(Criteria.where("_id").ne(new ObjectId(excludedMsgId)))
                .addCriteria(Criteria.where("deleted").is(false))
                .with(Sort.by(
                        Sort.Order.desc("createdAt"),
                        Sort.Order.desc("_id")
                ))
                .limit(1);

        MongoChatMessage document = primaryMongoTemplate.findOne(query, MongoChatMessage.class);

        return Optional.ofNullable(document);
    }

    @Override
    public Optional<MongoChatMessage> findLatestByRoomIdFromSecondary(ObjectId roomId) {
        if (roomId == null) {
            return Optional.empty();
        }

        Query query = new Query(
                Criteria.where("roomId")
                        .is(roomId)
                        .and("deleted")
                        .is(false)
        )
                .with(Sort.by(
                        Sort.Order.desc("createdAt"),
                        Sort.Order.desc("_id")
                ))
                .limit(1);

        MongoChatMessage document = secondaryMongoTemplate.findOne(query, MongoChatMessage.class);

        return Optional.ofNullable(document);
    }

    @Override
    public List<MongoChatMessage> listLatestMessagesByRoomIds(List<ObjectId> roomIds) {
        return listLatestMessagesByRoomIds(roomIds, primaryMongoTemplate);
    }

    @Override
    public List<MongoChatMessage> listLatestMessagesByRoomIdsFromSecondary(List<ObjectId> roomIds) {
        return listLatestMessagesByRoomIds(roomIds, secondaryMongoTemplate);
    }

    @Override
    public Set<ObjectId> insertIfAbsent(List<MongoChatMessage> messages) {
        if (messages == null || messages.isEmpty()) {
            return Set.of();
        }

        // 조회 후 삽입하면 그 사이 삭제 표식이 끼어들 수 있어, _id 로만 매칭하고 없을 때만 채운다.
        BulkOperations bulk = primaryMongoTemplate.bulkOps(BulkOperations.BulkMode.UNORDERED, MongoChatMessage.class);
        for (MongoChatMessage message : messages) {
            Update update = new Update()
                    .setOnInsert("roomId", message.getRoomId())
                    .setOnInsert("writerId", message.getWriterId())
                    .setOnInsert("content", message.getContent())
                    .setOnInsert("deleted", false)
                    .setOnInsert("createdAt", message.getCreatedAt());
            bulk.upsert(new Query(Criteria.where("_id").is(message.getId())), update);
        }

        return bulk.execute().getUpserts().stream()
                .map(upsert -> upsert.getId().asObjectId().getValue())
                .collect(Collectors.toUnmodifiableSet());
    }

    @Override
    public List<MongoChatMessage> listMessagesBefore(
            ObjectId roomId,
            ObjectId lastMsgId,
            Instant lastCreatedAt,
            int limit
    ) {
        Criteria base = Criteria.where("roomId")
                .is(roomId)
                .and("deleted")
                .is(false);

        Criteria createdAtLt = Criteria.where("createdAt").lt(lastCreatedAt);
        Criteria createdAtIs = Criteria.where("createdAt").is(lastCreatedAt);
        Criteria idLt = Criteria.where("_id").lt(lastMsgId);

        Criteria tieBreak = new Criteria().andOperator(createdAtIs, idLt);

        Criteria cursor = new Criteria().orOperator(createdAtLt, tieBreak);

        Query query = new Query(new Criteria().andOperator(base, cursor))
                .with(Sort.by(
                        Sort.Order.desc("createdAt"),
                        Sort.Order.desc("_id")
                ))
                .limit(limit)
                .maxTime(repairProperties.queryTimeout());

        return secondaryMongoTemplate.find(query, MongoChatMessage.class);
    }

    @Override
    public void softDeleteByRoomId(ObjectId roomId) {
        Query query = new Query(Criteria.where("roomId").is(roomId));

        Update update = new Update()
                .set("deleted", true)
                .set("deletedAt", Instant.now());

        primaryMongoTemplate.updateMulti(query, update, MongoChatMessage.class);
    }

    @Override
    public Optional<MongoChatMessage> markDeleted(ObjectId id, ObjectId roomId, Instant now) {
        // 방 ID 까지 조건에 넣어 다른 방의 같은 ID 는 바꾸지 않는다(upsert 가 _id 중복으로 실패한다).
        Query query = new Query(Criteria.where("_id").is(id).and("roomId").is(roomId));
        Update update = new Update()
                .set("deleted", true)
                .set("deletedAt", now)
                .unset("content")
                .unset("writerId");

        return Optional.ofNullable(primaryMongoTemplate.findAndModify(
                query,
                update,
                FindAndModifyOptions.options().upsert(true).returnNew(false),
                MongoChatMessage.class
        ));
    }

    private List<MongoChatMessage> listLatestMessagesByRoomIds(List<ObjectId> roomIds, MongoTemplate mongoTemplate) {
        if (roomIds == null || roomIds.isEmpty()) {
            return List.of();
        }

        Aggregation aggregation = Aggregation.newAggregation(
                Aggregation.match(
                        Criteria.where("roomId")
                                .in(roomIds)
                                .and("deleted")
                                .is(false)
                ),
                Aggregation.sort(Sort.by(
                        Sort.Order.asc("roomId"),
                        Sort.Order.desc("createdAt"),
                        Sort.Order.desc("_id")
                )),
                Aggregation.group("roomId")
                        .first(Aggregation.ROOT)
                        .as("doc"),
                Aggregation.replaceRoot("doc")
        ).withOptions(AggregationOptions.builder().maxTime(repairProperties.queryTimeout()).build());

        return mongoTemplate.aggregate(
                aggregation,
                MongoChatMessage.class,
                MongoChatMessage.class
        ).getMappedResults();
    }
}
