package org.example.common.test.outbox;

import org.example.common.outbox.application.port.out.OutboxEventListPublishPort;
import org.example.common.outbox.domain.OutboxDispatchType;
import org.example.common.outbox.domain.OutboxDomainType;
import org.example.common.outbox.domain.event.AbstractOutboxEventList;
import org.example.common.outbox.domain.event.OutboxEnvelope;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;

import javax.sql.DataSource;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

public interface OutboxStorageSmokeTest {
    @Test
    default void applicationPublishesToPendingOutbox(@Autowired ApplicationContext context) throws Exception {
        AbstractOutboxEventList batch = new AbstractOutboxEventList() {};
        batch.addEvent(new OutboxEnvelope<>(Map.of("value", "test"), "test.event.v1", "test-topic",
                "aggregate", "key", OutboxDispatchType.GENERAL, OutboxDomainType.CHAT));
        context.getBean(OutboxEventListPublishPort.class).publish(batch);

        try (var connection = context.getBean(DataSource.class).getConnection();
             var statement = connection.prepareStatement(
                     "SELECT status, event_type FROM event.outbox WHERE transaction_id = ?")) {
            statement.setString(1, batch.getTxId());
            try (var rows = statement.executeQuery()) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getString("status")).isEqualTo("PENDING");
                assertThat(rows.getString("event_type")).isEqualTo("test.event.v1");
                assertThat(rows.next()).isFalse();
            }
        }
    }
}
