package org.example.common.outbox.adapter.out;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.common.outbox.adapter.in.OutboxEventListListener;
import org.example.common.outbox.application.port.out.OutboxEventListPublishPort;
import org.example.common.outbox.application.service.OutboxService;
import org.example.common.outbox.domain.OutboxDomainType;
import org.example.common.outbox.domain.event.AbstractOutboxEvent;
import org.example.common.outbox.domain.event.AbstractOutboxEventList;
import org.example.common.time.ClockService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers
@DirtiesContext
@SpringBootTest(classes = OutboxTransactionIntegrationTest.Config.class)
class OutboxTransactionIntegrationTest {

    @Container
    private static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
            .withDatabaseName("event");

    @Autowired
    private OutboxEventListPublishPort publisher;
    @Autowired
    private JpaOutboxRepository outboxRepository;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "create-drop");
    }

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("CREATE TABLE IF NOT EXISTS business_record (id BIGINT PRIMARY KEY)");
        jdbcTemplate.update("DELETE FROM business_record");
        jdbcTemplate.update("DELETE FROM outbox");
    }

    @Test
    @DisplayName("업무 저장과 동기 발행 뒤 예외가 나면 업무와 Outbox 행이 모두 롤백된다")
    void publish_shouldRollBackWithBusinessWrite() {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        IllegalStateException failure = new IllegalStateException("business failed after publish");

        assertThatThrownBy(() -> transaction.executeWithoutResult(status -> {
            jdbcTemplate.update("INSERT INTO business_record (id) VALUES (1)");
            publisher.publish(eventList());
            outboxRepository.flush();

            assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM business_record", Long.class)).isEqualTo(1L);
            assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM outbox", Long.class)).isEqualTo(1L);
            throw failure;
        })).isSameAs(failure);

        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM business_record", Long.class)).isZero();
        assertThat(outboxRepository.count()).isZero();
    }

    private static AbstractOutboxEventList eventList() {
        AbstractOutboxEventList events = new AbstractOutboxEventList() {
        };
        events.addEvent(new TestOutboxEvent());
        return events;
    }

    private static class TestOutboxEvent extends AbstractOutboxEvent {

        private TestOutboxEvent() {
            super("test-topic", "business-record-1", "business-record-1");
        }

        @Override
        public OutboxDomainType getDomainType() {
            return OutboxDomainType.MARKET;
        }

        public String getDetail() {
            return "business record created";
        }
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @EntityScan(basePackageClasses = JpaOutbox.class)
    @EnableJpaRepositories(basePackageClasses = JpaOutboxRepository.class)
    @Import({OutboxService.class, OutboxEventListListener.class, SpringOutboxEventListPublishAdapter.class, ClockService.class})
    static class Config {

        @Bean
        public ObjectMapper objectMapper() {
            return new ObjectMapper();
        }
    }
}
