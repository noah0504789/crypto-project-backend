package org.example.chat.infra.exception;

import com.mongodb.MongoExecutionTimeoutException;
import config.TestMongoConfig;
import org.bson.Document;
import org.example.chat.exception.TemporaryChatPersistenceException;
import org.example.common.test.config.TestBootApplication;
import org.example.common.test.testcontainer.MongoDBTestContainerInitializer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.data.mongo.DataMongoTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.BasicQuery;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.test.context.ContextConfiguration;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

@DataMongoTest
@ContextConfiguration(
        classes = {TestBootApplication.class, TestMongoConfig.class},
        initializers = MongoDBTestContainerInitializer.class
)
class MongoQueryTimeoutTranslationIntegrationTest {

    private static final String COLLECTION = "query_timeout_probe";

    @Autowired
    @Qualifier("primaryMongoTemplate")
    private MongoTemplate mongoTemplate;

    @Test
    @DisplayName("실제 Mongo 에서 maxTime 을 넘긴 조회는 Spring 번역 뒤에도 일시 장애로 판정된다")
    void maxTimeExpiredIsTemporaryAfterSpringTranslation() {
        // given
        mongoTemplate.dropCollection(COLLECTION);
        mongoTemplate.insert(new Document("n", 1), COLLECTION);
        Query slowQuery = new BasicQuery("{ \"$where\": \"sleep(200) || true\" }")
                .maxTime(Duration.ofMillis(10));

        // when
        Throwable thrown = catchThrowable(() -> mongoTemplate.find(slowQuery, Document.class, COLLECTION));

        // then
        assertThat(thrown).isNotNull().hasRootCauseInstanceOf(MongoExecutionTimeoutException.class);
        assertThat(MongoChatPersistenceExceptionTranslator.translate("repair query timed out", (Exception) thrown))
                .isInstanceOf(TemporaryChatPersistenceException.class);
    }
}
