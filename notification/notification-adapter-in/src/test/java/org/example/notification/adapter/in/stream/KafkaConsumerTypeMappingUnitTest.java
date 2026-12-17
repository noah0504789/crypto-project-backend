package org.example.notification.adapter.in.stream;

import org.example.notification.application.event.dlq.NotificationSaveDlqEvent;
import org.example.notification.application.event.NotificationSaveEvent;
import org.apache.kafka.common.header.internals.RecordHeaders;
import org.example.common.enums.KafkaMessageType;
import org.example.common.test.kafka.KafkaConsumerJsonProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.support.mapping.AbstractJavaTypeMapper;
import org.springframework.kafka.support.serializer.JsonDeserializer;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.stream.Collectors;

import static java.util.Map.entry;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;

/**
 * 배포되는 {@code git-config-repo/dynamic/notification-service.yml} 값으로 __TypeId__ 헤더 해석을 검증한다.
 */
class KafkaConsumerTypeMappingUnitTest {

    private static final Map<KafkaMessageType, Class<?>> CONSUMED_EVENTS = Map.ofEntries(
            entry(KafkaMessageType.PRICE_ALERT_DETECTED, org.example.marketdetection.contract.event.PriceAlertDetectedEvent.class),
            entry(KafkaMessageType.NOTIFICATION_SAVE, NotificationSaveEvent.class),
            entry(KafkaMessageType.NOTIFICATION_SAVE_DLQ, NotificationSaveDlqEvent.class)
    );

    private JsonDeserializer<Object> deserializer;

    @BeforeEach
    void setUp() {
        deserializer = new JsonDeserializer<>();
        deserializer.configure(KafkaConsumerJsonProperties.load("notification-service"), false);
    }

    @Test
    @DisplayName("설정의 논리 이름 매핑이 이 서비스가 소비하는 이벤트 목록과 정확히 같다")
    void typeMappingMatchesConsumedEvents() {
        // given
        Map<String, Class<?>> expected = CONSUMED_EVENTS.entrySet().stream()
                .collect(Collectors.toMap(e -> e.getKey().getValue(), Map.Entry::getValue));

        // when
        Map<String, Class<?>> configured = ((AbstractJavaTypeMapper) deserializer.getTypeMapper()).getIdClassMapping();

        // then
        assertThat(configured).containsExactlyInAnyOrderEntriesOf(expected);
    }

    @Test
    @DisplayName("논리 이름 헤더로 이벤트 클래스를 고른다")
    void resolvesLogicalName() {
        CONSUMED_EVENTS.forEach((type, eventClass) ->
                assertThat(resolve(type.getValue())).isEqualTo(eventClass));
    }

    @Test
    @DisplayName("이행 중 옛 클래스 이름 헤더도 trusted 패키지 안이라 같은 클래스로 읽힌다")
    void resolvesLegacyClassName() {
        CONSUMED_EVENTS.values().forEach(eventClass ->
                assertThat(resolve(eventClass.getName())).isEqualTo(eventClass));
    }

    @Test
    @DisplayName("생산 이벤트의 getMessageType() 은 소비자 매핑의 논리 이름과 같다")
    void producerMessageTypeMatchesMapping() {
        NotificationSaveEvent event = mock(NotificationSaveEvent.class, CALLS_REAL_METHODS);
        assertThat(event.getMessageType()).isEqualTo(KafkaMessageType.NOTIFICATION_SAVE.getValue());

        NotificationSaveDlqEvent dlqEvent = mock(NotificationSaveDlqEvent.class, CALLS_REAL_METHODS);
        assertThat(dlqEvent.getMessageType()).isEqualTo(KafkaMessageType.NOTIFICATION_SAVE_DLQ.getValue());
    }

    private Class<?> resolve(String typeId) {
        RecordHeaders headers = new RecordHeaders();
        headers.add(AbstractJavaTypeMapper.DEFAULT_CLASSID_FIELD_NAME, typeId.getBytes(StandardCharsets.UTF_8));

        return deserializer.getTypeMapper().toJavaType(headers).getRawClass();
    }
}
