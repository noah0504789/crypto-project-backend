package org.example.common.inbox.event;

import org.example.common.inbox.domain.event.InboxEventHeaders;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.Message;
import org.springframework.messaging.support.MessageBuilder;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InboxEventHeadersUnitTest {

    @Test
    @DisplayName("byte 배열 event_id 헤더를 문자열로 추출한다")
    void extractsByteArrayEventId() {
        Message<String> message = MessageBuilder.withPayload("payload")
                .setHeader("event_id", "event-1".getBytes(StandardCharsets.UTF_8))
                .build();

        assertThat(InboxEventHeaders.readEventId(message)).isEqualTo("event-1");
    }

    @Test
    @DisplayName("문자열 event_id 헤더를 추출한다")
    void extractsStringEventId() {
        Message<String> message = MessageBuilder.withPayload("payload")
                .setHeader("event_id", "event-1")
                .build();

        assertThat(InboxEventHeaders.readEventId(message)).isEqualTo("event-1");
    }

    @Test
    @DisplayName("event_id 헤더가 없으면 예외를 던진다")
    void rejectsMissingEventId() {
        Message<String> message = MessageBuilder.withPayload("payload").build();

        assertThatThrownBy(() -> InboxEventHeaders.readEventId(message))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("event_id header is missing");
    }
}
