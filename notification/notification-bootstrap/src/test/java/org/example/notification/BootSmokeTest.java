package org.example.notification;

import org.example.common.test.testcontainer.KafkaTestContainerInitializer;
import org.example.common.test.testcontainer.MongoDBTestContainerInitializer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.ApplicationContext;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.example.common.inbox.application.port.out.InboxRecordPort;
import org.example.common.outbox.application.port.out.OutboxEventListPublishPort;
import org.example.common.outbox.domain.OutboxDispatchType;
import org.example.common.outbox.domain.OutboxDomainType;
import org.example.common.outbox.domain.event.AbstractOutboxEventList;
import org.example.common.outbox.domain.event.OutboxEnvelope;
import org.springframework.test.context.ContextConfiguration;

import java.time.Duration;
import java.util.Map;
import javax.sql.DataSource;

import static com.mongodb.client.model.Filters.eq;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * 부팅 스모크: Config Server 없이 실제 git-config-repo 설정 + Testcontainers(mongo, kafka)로
 * ApplicationContext(MongoDB Inbox·Outbox 와 알림 저장 포함)가 MySQL 없이 부팅되는지 검증한다.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "grpc.server.port=0",
                // MongoConfig가 읽는 db 이름을 Testcontainer 기본 db(test)로 맞춘다(원래는 시크릿 체인).
                "mongo.db=test"
        })
@ContextConfiguration(initializers = {
        MongoDBTestContainerInitializer.class,
        KafkaTestContainerInitializer.class
})
class BootSmokeTest {

    @Autowired
    Environment environment;

    @Autowired
    ApplicationContext context;

    @Autowired
    InboxRecordPort inbox;

    @Autowired
    OutboxEventListPublishPort outbox;

    @Autowired
    MongoTemplate mongo;

    @Autowired
    @Qualifier("notificationMongoTransactionManager")
    PlatformTransactionManager transactionManager;

    @Test
    @DisplayName("ApplicationContext가 정상 부팅되고 Kafka JSON 이벤트 패키지를 신뢰한다")
    void contextLoads() {
        assertThat(environment.getProperty(
                "spring.cloud.stream.kafka.binder.consumer-properties.spring.json.trusted.packages"
        )).isEqualTo("*");
        assertThat(environment.getProperty("grpc.client.market-client.address"))
                .isEqualTo("discovery:///market-service");
        assertThat(environment.getProperty("notification.price-alert.max-event-age", Duration.class))
                .isEqualTo(Duration.ofSeconds(10));
        assertConsumerOffsetPolicy("priceAlertDetectedEventConsumer-in-0");
        assertConsumerOffsetPolicy("notificationEventConsumer-in-0");
    }

    @Test
    @DisplayName("MySQL 없이 중복 방지 기록과 발행 기록을 MongoDB 한 트랜잭션에 함께 남긴다")
    void recordsInboxAndOutboxInMongo() {
        AbstractOutboxEventList batch = new AbstractOutboxEventList() {};
        batch.addEvent(new OutboxEnvelope<>(Map.of("value", "test"), "test.event.v1", "test-topic",
                "aggregate", "key", OutboxDispatchType.GENERAL, OutboxDomainType.NOTIFICATION));

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            inbox.record("smoke", "event-1");
            outbox.publish(batch);
        });

        assertThat(context.getBeanNamesForType(DataSource.class)).isEmpty();
        assertThat(mongo.getCollection("inbox").countDocuments(eq("_id", "smoke:event-1"))).isEqualTo(1);
        assertThat(mongo.getCollection("outbox").countDocuments(eq("transactionId", batch.getTxId()))).isEqualTo(1);
    }

    private void assertConsumerOffsetPolicy(String bindingName) {
        String prefix = "spring.cloud.stream.kafka.bindings.%s.consumer.".formatted(bindingName);

        assertThat(environment.getProperty(prefix + "reset-offsets", Boolean.class)).isFalse();
        assertThat(environment.getProperty(prefix + "start-offset")).isEqualTo("latest");
        assertThat(environment.getProperty(prefix + "ack-mode")).isEqualTo("record");
    }
}
