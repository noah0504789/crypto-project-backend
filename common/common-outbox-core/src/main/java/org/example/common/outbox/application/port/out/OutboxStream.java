package org.example.common.outbox.application.port.out;

/** 순서를 지켜야 하는 발행 단위(목적지 토픽 + 파티션 키). */
public record OutboxStream(String destination, String partitionKey) {
}
