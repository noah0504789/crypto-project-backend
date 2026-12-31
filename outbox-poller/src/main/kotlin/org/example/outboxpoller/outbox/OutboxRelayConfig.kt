package org.example.outboxpoller.outbox

import com.mongodb.client.MongoClient
import org.example.common.dlq.adapter.out.JpaDlqRelayAdapter
import org.example.common.dlq.adapter.out.mongo.MongoDlqRelayAdapter
import org.example.common.outbox.adapter.out.JpaOutboxRelayAdapter
import org.example.common.outbox.adapter.out.mongo.MongoOutbox
import org.example.common.outbox.adapter.out.mongo.MongoOutboxRelayAdapter
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/** 릴레이가 돌 저장소 목록을 만든다. MongoDB 릴레이 어댑터는 설정의 DB 마다 하나씩 필요해 클래스 스캔으로 등록할 수 없다. */
@Configuration
class OutboxRelayConfig {

    @Bean
    fun outboxRelayStores(
        jpaOutboxRelayAdapter: JpaOutboxRelayAdapter,
        jpaDlqRelayAdapter: JpaDlqRelayAdapter,
        mongoClient: MongoClient,
        mongoProperties: MongoOutboxPollerProperties,
    ): OutboxRelayStores {
        val mysql = OutboxRelayStore("mysql", jpaOutboxRelayAdapter, jpaDlqRelayAdapter)
        val mongo = mongoProperties.databases
            .filterValues { it.isNotBlank() }
            .map { (name, database) ->
                val rows = mongoClient.getDatabase(database).getCollection(MongoOutbox.COLLECTION)
                OutboxRelayStore(name, MongoOutboxRelayAdapter(rows), MongoDlqRelayAdapter(rows))
            }
        return OutboxRelayStores(listOf(mysql) + mongo)
    }
}
