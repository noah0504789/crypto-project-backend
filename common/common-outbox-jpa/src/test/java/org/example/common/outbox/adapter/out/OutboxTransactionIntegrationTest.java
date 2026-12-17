package org.example.common.outbox.adapter.out;

import org.example.common.dlq.adapter.out.JpaDlqRepository;

import org.example.common.dlq.adapter.out.JpaDlq;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.common.outbox.adapter.in.OutboxEventListListener;
import org.example.common.outbox.application.service.OutboxSaveService;
import org.example.common.outbox.application.port.out.OutboxEventListPublishPort;
import org.example.common.outbox.domain.OutboxDispatchType;
import org.example.common.outbox.domain.OutboxDomainType;
import org.example.common.outbox.domain.OutboxStatus;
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

import java.time.LocalDateTime;
import java.util.List;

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
    private JpaOutboxRelayAdapter relay;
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

    @Test
    @DisplayName("오래된 FAILED부터 배치만큼 PENDING으로 되돌리고 재시도 횟수를 초기화한다")
    void requeueFailed_restoresOldestFailedRows() {
        JpaOutbox later = failed("a-later", OutboxDispatchType.GENERAL);
        JpaOutbox oldest = failed("z-oldest", OutboxDispatchType.BROADCAST);
        JpaOutbox pending = pending("pending", OutboxDispatchType.GENERAL);
        JpaOutbox published = pending("published", OutboxDispatchType.GENERAL);
        published.markPublished();
        outboxRepository.saveAllAndFlush(List.of(later, oldest, pending, published));
        jdbcTemplate.update("UPDATE outbox SET created_at = ? WHERE id = ?",
                LocalDateTime.of(2025, 12, 1, 0, 0), oldest.getId());

        assertThat(relay.requeueFailed(1)).isEqualTo(1);

        JpaOutbox requeued = outboxRepository.findById(oldest.getId()).orElseThrow();
        assertThat(requeued.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(requeued.getRetryCnt()).isZero();
        assertThat(requeued.getDispatchType()).isEqualTo(OutboxDispatchType.BROADCAST);
        assertThat(requeued.getPartitionKey()).isEqualTo(oldest.getPartitionKey());
        assertThat(requeued.getCreatedAt()).isEqualTo(LocalDateTime.of(2025, 12, 1, 0, 0));
        assertThat(outboxRepository.findById(later.getId()).orElseThrow().getStatus()).isEqualTo(OutboxStatus.FAILED);
        assertThat(outboxRepository.findById(pending.getId()).orElseThrow().getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(outboxRepository.findById(published.getId()).orElseThrow().getStatus()).isEqualTo(OutboxStatus.PUBLISHED);

        assertThat(relay.requeueFailed(1)).isEqualTo(1);
        assertThat(relay.requeueFailed(1)).isZero();
    }

    private JpaOutbox failed(String id, OutboxDispatchType dispatchType) {
        JpaOutbox outbox = pending(id, dispatchType);
        outbox.increaseRetryCnt();
        outbox.markFailed();
        return outbox;
    }

    private JpaOutbox pending(String id, OutboxDispatchType dispatchType) {
        return JpaOutbox.ofPending(id, "tx", id, "test-topic", "test-key", "{}",
                "test-event", OutboxDomainType.CHAT, dispatchType);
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

        @Override
        public String getMessageType() {
            return "test.event.v1";
        }

        public String getDetail() {
            return "business record created";
        }
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @EntityScan(basePackageClasses = {JpaOutbox.class, JpaDlq.class})
    @EnableJpaRepositories(basePackageClasses = {JpaOutboxRepository.class, JpaDlqRepository.class})
    @Import({JpaOutboxAdapter.class, OutboxSaveService.class, OutboxEventListListener.class, SpringOutboxEventListPublishAdapter.class, ClockService.class})
    static class Config {

        @Bean
        public ObjectMapper objectMapper() {
            return new ObjectMapper();
        }

        @Bean
        public JpaOutboxRelayAdapter jpaOutboxRelayAdapter(JpaOutboxRepository jpaOutboxRepository) {
            return new JpaOutboxRelayAdapter(jpaOutboxRepository);
        }
    }
}
