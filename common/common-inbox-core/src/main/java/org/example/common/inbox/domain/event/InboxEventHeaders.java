package org.example.common.inbox.domain.event;

import org.example.common.enums.KafkaHeaderKey;
import org.springframework.messaging.Message;

import java.nio.charset.StandardCharsets;

public final class InboxEventHeaders {

    private InboxEventHeaders() {
    }

    public static String readEventId(Message<?> message) {
        Object header = message.getHeaders().get(KafkaHeaderKey.EVENT_ID.value());

        if (header instanceof byte[] bytes) {
            String value = new String(bytes, StandardCharsets.UTF_8);
            if (!value.isBlank()) {
                return value;
            }
        }
        if (header instanceof String value && !value.isBlank()) {
            return value;
        }

        throw new IllegalArgumentException("event_id header is missing");
    }
}
