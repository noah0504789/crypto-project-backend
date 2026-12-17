package org.example.common.inbox.adapter.out.mongo;

import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.example.common.inbox.application.port.out.InboxRecordPort;
import org.example.common.inbox.exception.DuplicateInboxException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.MongoDatabaseUtils;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;

import java.util.Date;

/** 소비자별 처리 이벤트를 업무와 같은 MongoDB 트랜잭션에 기록한다. 같은 (consumer, event) 는 _id 로 한 번만 들어간다. */
@Component
@RequiredArgsConstructor
public class MongoInboxRecordAdapter implements InboxRecordPort {

    public static final String COLLECTION = "inbox";

    private final MongoTemplate mongo;

    @Override
    public void record(String consumerName, String eventId) {
        // 중복 방지 기록이 업무·발행 기록과 따로 커밋되면 이벤트가 사라지거나 두 번 처리된다.
        if (!MongoDatabaseUtils.isTransactionActive(mongo.getMongoDatabaseFactory())) {
            throw new IllegalStateException("Mongo inbox requires an active business Mongo transaction");
        }
        Document row = new Document("_id", consumerName + ":" + eventId)
                .append("consumerName", consumerName)
                .append("eventId", eventId)
                .append("createdAt", new Date());
        try {
            mongo.execute(COLLECTION, collection -> collection.insertOne(row));
        } catch (DuplicateKeyException e) {
            throw new DuplicateInboxException(consumerName, eventId, e);
        }
    }
}
