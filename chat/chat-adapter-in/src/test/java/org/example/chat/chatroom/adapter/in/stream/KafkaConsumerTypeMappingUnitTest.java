package org.example.chat.chatroom.adapter.in.stream;

import org.example.chat.chatmessage.application.event.ChatMessagePersistEvent;
import org.example.chat.chatmessage.application.event.dlq.ChatMessagePersistDlqEvent;
import org.example.chat.chatroom.application.event.ChatRoomActiveEvent;
import org.example.chat.chatroom.application.event.ChatRoomCacheActivityInvalidateEvent;
import org.example.chat.chatroom.application.event.ChatRoomCacheDeleteEvent;
import org.example.chat.chatroom.application.event.ChatRoomCacheInfoInvalidateEvent;
import org.example.chat.chatroom.application.event.ChatRoomCacheSaveEvent;
import org.example.chat.chatroom.application.event.ChatRoomCacheUpdateEvent;
import org.example.chat.chatroom.application.event.dlq.ChatRoomActiveDlqEvent;
import org.example.chat.chatroom.application.event.dlq.ChatRoomCacheActivityInvalidateDlqEvent;
import org.example.chat.chatroom.application.event.dlq.ChatRoomCacheDeleteDlqEvent;
import org.example.chat.chatroom.application.event.dlq.ChatRoomCacheInfoInvalidateDlqEvent;
import org.example.chat.chatroom.application.event.dlq.ChatRoomCacheSaveDlqEvent;
import org.example.chat.chatroom.application.event.dlq.ChatRoomCacheUpdateDlqEvent;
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

/**
 * 배포되는 {@code git-config-repo/dynamic/chat-service.yml} 값으로 __TypeId__ 헤더 해석을 검증한다.
 */
class KafkaConsumerTypeMappingUnitTest {

    private static final Map<KafkaMessageType, Class<?>> CONSUMED_EVENTS = Map.ofEntries(
            entry(KafkaMessageType.CHAT_MESSAGE_PERSIST, ChatMessagePersistEvent.class),
            entry(KafkaMessageType.CHAT_ROOM_ACTIVE, ChatRoomActiveEvent.class),
            entry(KafkaMessageType.CHAT_ROOM_CACHE_SAVE, ChatRoomCacheSaveEvent.class),
            entry(KafkaMessageType.CHAT_ROOM_CACHE_UPDATE, ChatRoomCacheUpdateEvent.class),
            entry(KafkaMessageType.CHAT_ROOM_CACHE_DELETE, ChatRoomCacheDeleteEvent.class),
            entry(KafkaMessageType.CHAT_ROOM_CACHE_INFO_INVALIDATE, ChatRoomCacheInfoInvalidateEvent.class),
            entry(KafkaMessageType.CHAT_ROOM_CACHE_ACTIVITY_INVALIDATE, ChatRoomCacheActivityInvalidateEvent.class),
            entry(KafkaMessageType.CHAT_MESSAGE_PERSIST_DLQ, ChatMessagePersistDlqEvent.class),
            entry(KafkaMessageType.CHAT_ROOM_ACTIVE_DLQ, ChatRoomActiveDlqEvent.class),
            entry(KafkaMessageType.CHAT_ROOM_CACHE_SAVE_DLQ, ChatRoomCacheSaveDlqEvent.class),
            entry(KafkaMessageType.CHAT_ROOM_CACHE_UPDATE_DLQ, ChatRoomCacheUpdateDlqEvent.class),
            entry(KafkaMessageType.CHAT_ROOM_CACHE_DELETE_DLQ, ChatRoomCacheDeleteDlqEvent.class),
            entry(KafkaMessageType.CHAT_ROOM_CACHE_INFO_INVALIDATE_DLQ, ChatRoomCacheInfoInvalidateDlqEvent.class),
            entry(KafkaMessageType.CHAT_ROOM_CACHE_ACTIVITY_INVALIDATE_DLQ, ChatRoomCacheActivityInvalidateDlqEvent.class)
    );

    private JsonDeserializer<Object> deserializer;

    @BeforeEach
    void setUp() {
        deserializer = new JsonDeserializer<>();
        deserializer.configure(KafkaConsumerJsonProperties.load("chat-service"), false);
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


    private Class<?> resolve(String typeId) {
        RecordHeaders headers = new RecordHeaders();
        headers.add(AbstractJavaTypeMapper.DEFAULT_CLASSID_FIELD_NAME, typeId.getBytes(StandardCharsets.UTF_8));

        return deserializer.getTypeMapper().toJavaType(headers).getRawClass();
    }
}
