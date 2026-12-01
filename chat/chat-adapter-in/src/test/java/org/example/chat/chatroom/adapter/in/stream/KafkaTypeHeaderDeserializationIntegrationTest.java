package org.example.chat.chatroom.adapter.in.stream;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.example.chat.chatroom.application.event.ChatRoomActiveEvent;
import org.example.common.enums.KafkaMessageType;
import org.example.common.test.kafka.KafkaConsumerJsonProperties;
import org.example.common.test.testcontainer.KafkaTestContainer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.support.mapping.AbstractJavaTypeMapper;
import org.springframework.kafka.support.serializer.JsonDeserializer;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 생산자가 논리 이름으로 바뀌는 이행 기간에 토픽에는 두 형식의 헤더가 섞인다. 배포 설정으로 구성한 소비자가 둘 다 같은 이벤트로 읽는지 본다.
 */
class KafkaTypeHeaderDeserializationIntegrationTest {

    private static final Duration POLL_TIMEOUT = Duration.ofSeconds(30);

    @BeforeAll
    static void startKafka() {
        KafkaTestContainer.container.start();
    }

    @Test
    @DisplayName("논리 이름 헤더와 옛 클래스 이름 헤더 메시지를 실제 Kafka 에서 같은 이벤트로 역직렬화한다")
    void deserializesLogicalAndLegacyTypeHeaders() throws Exception {
        // given
        String topic = "type-header-" + UUID.randomUUID();
        ChatRoomActiveEvent event = new ChatRoomActiveEvent("room-1", "member-1", 1L, 2L);
        String payload = new ObjectMapper().writeValueAsString(event);

        try (KafkaProducer<String, String> producer = new KafkaProducer<>(producerProperties())) {
            producer.send(record(topic, KafkaMessageType.CHAT_ROOM_ACTIVE.getValue(), payload)).get();
            producer.send(record(topic, ChatRoomActiveEvent.class.getName(), payload)).get();
        }

        // when
        List<Object> values = consume(topic, 2);

        // then
        assertThat(values)
                .hasSize(2)
                .allSatisfy(value -> assertThat(value)
                        .isInstanceOfSatisfying(ChatRoomActiveEvent.class, joined -> {
                            assertThat(joined.getId()).isEqualTo("room-1");
                            assertThat(joined.getMemberId()).isEqualTo("member-1");
                        }));
    }

    private ProducerRecord<String, String> record(String topic, String typeId, String payload) {
        ProducerRecord<String, String> record = new ProducerRecord<>(topic, "room-1", payload);
        record.headers().add(AbstractJavaTypeMapper.DEFAULT_CLASSID_FIELD_NAME, typeId.getBytes(StandardCharsets.UTF_8));
        return record;
    }

    private List<Object> consume(String topic, int expected) {
        List<Object> values = new ArrayList<>();
        long deadline = System.nanoTime() + POLL_TIMEOUT.toNanos();

        try (KafkaConsumer<String, Object> consumer = new KafkaConsumer<>(consumerProperties())) {
            consumer.subscribe(List.of(topic));

            while (values.size() < expected && System.nanoTime() < deadline) {
                for (ConsumerRecord<String, Object> record : consumer.poll(Duration.ofMillis(500))) {
                    values.add(record.value());
                }
            }
        }
        return values;
    }

    private Map<String, Object> producerProperties() {
        Map<String, Object> properties = new HashMap<>();
        properties.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, KafkaTestContainer.container.getBootstrapServers());
        properties.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        properties.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        return properties;
    }

    private Map<String, Object> consumerProperties() {
        Map<String, Object> properties = new HashMap<>(KafkaConsumerJsonProperties.load("chat-service"));
        properties.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KafkaTestContainer.container.getBootstrapServers());
        properties.put(ConsumerConfig.GROUP_ID_CONFIG, "type-header-" + UUID.randomUUID());
        properties.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        properties.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        properties.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, JsonDeserializer.class);
        return properties;
    }
}
