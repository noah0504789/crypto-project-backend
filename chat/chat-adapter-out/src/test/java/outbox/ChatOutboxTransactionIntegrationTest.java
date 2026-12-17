package outbox;

import org.example.common.time.ClockService;
import org.example.common.outbox.adapter.out.mongo.MongoOutbox;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import org.bson.Document;
import org.example.common.outbox.application.port.out.OutboxEventListPublishPort;
import org.example.common.outbox.exception.OutboxPersistenceException;
import org.springframework.transaction.TransactionDefinition;
import org.example.common.outbox.domain.OutboxDispatchType;
import org.example.common.outbox.domain.OutboxDomainType;
import org.example.common.outbox.domain.event.AbstractOutboxEventList;
import org.example.common.outbox.domain.event.OutboxEnvelope;
import org.example.common.outbox.adapter.in.OutboxEventListListener;
import org.example.common.outbox.adapter.out.mongo.MongoOutboxAdapter;
import org.example.common.outbox.application.service.OutboxSaveService;
import org.example.common.outbox.adapter.out.SpringOutboxEventListPublishAdapter;
import org.springframework.context.ApplicationEventPublisher;
import org.example.common.test.testcontainer.MongoDBTestContainerInitializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.mongodb.MongoDatabaseFactory;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.SimpleMongoClientDatabaseFactory;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 실제 Mongo 트랜잭션으로, 서비스가 연 업무 트랜잭션에 발행 기록이 묶이는지 확인한다(chat 서비스가 트랜잭션을 관장한다). */
@SpringJUnitConfig(
        classes = ChatOutboxTransactionIntegrationTest.Config.class,
        initializers = MongoDBTestContainerInitializer.class
)
class ChatOutboxTransactionIntegrationTest {

    private static final String BUSINESS = "business";

    @Autowired
    private OutboxEventListPublishPort outbox;

    @Autowired
    private MongoTemplate mongo;

    @Autowired
    private MongoTransactionManager chatMongoTransactionManager;

    private TransactionTemplate transaction;

    @BeforeEach
    void setUp() {
        mongo.getDb().drop();
        mongo.createCollection(BUSINESS);
        mongo.createCollection(MongoOutbox.COLLECTION);
        transaction = new TransactionTemplate(chatMongoTransactionManager);
    }

    @Test
    @DisplayName("업무 트랜잭션 안의 발행 기록은 업무 쓰기와 함께 커밋된다")
    void publishCommitsWithBusinessWrite() {
        transaction.executeWithoutResult(status -> {
            writeBusiness();
            outbox.publish(events());
        });

        assertThat(count(BUSINESS)).isEqualTo(1);
        assertThat(count(MongoOutbox.COLLECTION)).isEqualTo(1);
    }

    @Test
    @DisplayName("업무 트랜잭션이 롤백되면 발행 기록도 남지 않는다")
    void publishRollsBackWithBusinessWrite() {
        transaction.executeWithoutResult(status -> {
            writeBusiness();
            outbox.publish(events());
            status.setRollbackOnly();
        });

        assertThat(count(BUSINESS)).isZero();
        assertThat(count(MongoOutbox.COLLECTION)).isZero();
    }

    @Test
    @DisplayName("업무 커밋 뒤(afterCommit)의 보정 발행은 새 트랜잭션으로 열면 실제 커밋된다")
    void publishInNewTransactionAfterCommitIsCommitted() {
        TransactionTemplate newTransaction = new TransactionTemplate(chatMongoTransactionManager);
        newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        transaction.executeWithoutResult(status -> {
            writeBusiness();
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    newTransaction.executeWithoutResult(inner -> outbox.publish(events()));
                }
            });
        });

        assertThat(count(BUSINESS)).isEqualTo(1);
        assertThat(count(MongoOutbox.COLLECTION)).isEqualTo(1);
    }

    @Test
    @DisplayName("서비스가 트랜잭션을 열지 않으면 발행 기록을 거부한다")
    void publishWithoutTransactionIsRejected() {
        assertThatThrownBy(() -> outbox.publish(events()))
                .isInstanceOf(OutboxPersistenceException.class)
                .hasRootCauseInstanceOf(IllegalStateException.class);

        assertThat(count(MongoOutbox.COLLECTION)).isZero();
    }

    private void writeBusiness() {
        mongo.execute(BUSINESS, collection -> collection.insertOne(new Document("_id", "room-1")));
    }

    private long count(String collection) {
        return mongo.getCollection(collection).countDocuments();
    }

    private static Events events() {
        return AbstractOutboxEventList.of(Events::new, new OutboxEnvelope<>(
                "body", "event.v1", "topic", "room-1", "room-1", OutboxDispatchType.GENERAL, OutboxDomainType.CHAT));
    }

    private static class Events extends AbstractOutboxEventList {
    }

    @Configuration
    @EnableTransactionManagement
    static class Config {

        @Bean(destroyMethod = "close")
        MongoClient mongoClient(@Value("${spring.data.mongodb.uri}") String uri) {
            return MongoClients.create(uri);
        }

        @Bean
        MongoDatabaseFactory mongoDatabaseFactory(MongoClient mongoClient) {
            return new SimpleMongoClientDatabaseFactory(mongoClient, "chat_outbox_tx");
        }

        @Bean
        MongoTemplate mongoTemplate(MongoDatabaseFactory mongoDatabaseFactory) {
            return new MongoTemplate(mongoDatabaseFactory);
        }

        @Bean("chatMongoTransactionManager")
        MongoTransactionManager chatMongoTransactionManager(MongoDatabaseFactory mongoDatabaseFactory) {
            return new MongoTransactionManager(mongoDatabaseFactory);
        }

        @Bean
        MongoOutboxAdapter mongoOutboxAdapter(MongoTemplate mongo) {
            return new MongoOutboxAdapter(mongo, new ObjectMapper(), new ClockService());
        }

        @Bean
        OutboxSaveService outboxSaveService(MongoOutboxAdapter mongoOutboxAdapter) {
            return new OutboxSaveService(mongoOutboxAdapter);
        }

        @Bean
        OutboxEventListListener outboxEventListListener(OutboxSaveService outboxSaveService) {
            return new OutboxEventListListener(outboxSaveService);
        }

        @Bean
        SpringOutboxEventListPublishAdapter springOutboxEventListPublishAdapter(ApplicationEventPublisher publisher) {
            return new SpringOutboxEventListPublishAdapter(publisher);
        }
    }
}
