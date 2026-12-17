package org.example.outboxpoller;

import org.example.common.dlq.adapter.out.mongo.MongoDlqAdapter;
import org.example.common.outbox.adapter.out.mongo.MongoOutboxAdapter;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurationExcludeFilter;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.context.TypeExcludeFilter;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.scheduling.annotation.EnableScheduling;

// 폴러는 Outbox 를 읽기만 한다. 생산 서비스용 Mongo 어댑터(기록·인덱스 생성)는 띄우지 않는다.
@SpringBootConfiguration
@EnableAutoConfiguration
@ComponentScan(basePackages = "org.example", excludeFilters = {
        @ComponentScan.Filter(type = FilterType.CUSTOM, classes = TypeExcludeFilter.class),
        @ComponentScan.Filter(type = FilterType.CUSTOM, classes = AutoConfigurationExcludeFilter.class),
        @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = {MongoOutboxAdapter.class, MongoDlqAdapter.class})
})
@ConfigurationPropertiesScan(basePackages = "org.example")
@EnableScheduling
public class Main {
    public static void main(String[] args) {
        new SpringApplication(Main.class).run(args);
    }
}
