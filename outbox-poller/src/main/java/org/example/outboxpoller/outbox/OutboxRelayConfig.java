package org.example.outboxpoller.outbox;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoCollection;
import org.bson.Document;
import org.example.common.dlq.adapter.out.JpaDlqRelayAdapter;
import org.example.common.dlq.adapter.out.mongo.MongoDlqRelayAdapter;
import org.example.common.outbox.adapter.out.JpaOutboxRelayAdapter;
import org.example.common.outbox.adapter.out.mongo.MongoOutbox;
import org.example.common.outbox.adapter.out.mongo.MongoOutboxRelayAdapter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.List;

/** 릴레이가 돌 저장소 목록을 만든다. MongoDB 릴레이 어댑터는 설정의 DB 마다 하나씩 필요해 클래스 스캔으로 등록할 수 없다. */
@Configuration
public class OutboxRelayConfig {

    @Bean
    public OutboxRelayStores outboxRelayStores(
            JpaOutboxRelayAdapter jpaOutboxRelayAdapter,
            JpaDlqRelayAdapter jpaDlqRelayAdapter,
            MongoClient mongoClient,
            MongoOutboxPollerProperties mongoProperties
    ) {
        List<OutboxRelayStore> stores = new ArrayList<>();
        stores.add(new OutboxRelayStore("mysql", jpaOutboxRelayAdapter, jpaDlqRelayAdapter));
        mongoProperties.databases().forEach((name, database) -> {
            if (database == null || database.isBlank()) {
                return;
            }
            MongoCollection<Document> rows = mongoClient.getDatabase(database).getCollection(MongoOutbox.COLLECTION);
            stores.add(new OutboxRelayStore(name, new MongoOutboxRelayAdapter(rows), new MongoDlqRelayAdapter(rows)));
        });
        return new OutboxRelayStores(stores);
    }
}
