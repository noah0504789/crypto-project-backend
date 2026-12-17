package org.example.outboxpoller.outbox;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.Map;

/** 폴링할 서비스별 MongoDB 이름(mongo.databases). 연결은 mongo.yml 의 공용 연결 하나를 쓰고, 이름이 빈 저장소는 폴링하지 않는다. */
@ConfigurationProperties(prefix = "mongo")
public record MongoOutboxPollerProperties(Map<String, String> databases) {

    public MongoOutboxPollerProperties {
        databases = databases == null ? Map.of() : Map.copyOf(databases);
    }
}
