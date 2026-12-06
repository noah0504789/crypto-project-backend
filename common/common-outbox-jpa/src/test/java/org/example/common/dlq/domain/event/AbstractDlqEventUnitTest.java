package org.example.common.dlq.domain.event;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.common.outbox.domain.OutboxDomainType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AbstractDlqEventUnitTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    @DisplayName("하위 클래스가 재정의한 논리 이름도 payload 에 싣지 않는다")
    void serialize_shouldExcludeMessageType() throws Exception {
        String json = objectMapper.writeValueAsString(new TestDlqEvent("value"));

        assertThat(json).doesNotContain("messageType", "test.dlq.v1");
        assertThat(json).contains("\"content\":\"value\"");
    }

    private static final class TestDlqEvent extends AbstractDlqEvent {

        private final String content;

        @JsonCreator
        private TestDlqEvent(@JsonProperty("content") String content) {
            super("source-1", "aggregate-1", "topic-1.dlq", OutboxDomainType.CHAT, "error");
            this.content = content;
        }

        public String getContent() {
            return content;
        }

        @Override
        public String getMessageType() {
            return "test.dlq.v1";
        }
    }
}
