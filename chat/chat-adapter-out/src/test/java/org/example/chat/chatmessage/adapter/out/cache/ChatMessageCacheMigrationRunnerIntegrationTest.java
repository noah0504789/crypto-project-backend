package org.example.chat.chatmessage.adapter.out.cache;

import config.TestRedisConfig;
import org.example.chat.chatmessage.domain.model.ChatMessage;
import org.example.chat.infra.redis.ChatMessageCacheMigrationRunner;
import org.example.common.redis.codec.RedisValueCodec;
import org.example.common.test.config.TestBootApplication;
import org.example.common.test.testcontainer.RedisTestContainerInitializer;
import org.example.common.time.Clock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.autoconfigure.data.redis.DataRedisTest;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.example.common.enums.RedisKey.CHAT_MESSAGE_BODY;
import static org.example.common.enums.RedisKey.CHAT_MESSAGE_INFO;
import static org.example.common.enums.RedisKey.CHAT_MESSAGE_ORDER;

@DataRedisTest(properties = {"spring.data.redis.repositories.enabled=false"})
@ContextConfiguration(
        classes = {TestBootApplication.class, TestRedisConfig.class},
        initializers = RedisTestContainerInitializer.class
)
class ChatMessageCacheMigrationRunnerIntegrationTest {

    private static final String ROOM_ID = "000000000000000000000001";

    @Autowired
    private RedisTemplate<String, String> masterHashRedisTemplate;

    @Autowired
    @Qualifier("migrateChatMessageCache_lua")
    private RedisScript<Long> migrateChatMessageCache;

    @Autowired
    @Qualifier("redisChatMessageCodec")
    private RedisValueCodec<ChatMessage> codec;

    @Autowired
    private RedisChatMessageAdapter cache;

    @MockitoBean
    private Clock clock;

    @BeforeEach
    void setUp() {
        try (RedisConnection connection = masterHashRedisTemplate.getRequiredConnectionFactory().getConnection()) {
            connection.serverCommands().flushAll();
        }
    }

    @Test
    @DisplayName("이전 구조(본문 JSON 을 정렬 집합 멤버로)의 메시지를 순서·본문으로 옮기고 이전 키를 지운다. 두 번 돌아도 결과가 같다")
    void migratesLegacyMessages() {
        // given: 아직 MongoDB 에 저장되지 않은 메시지도 이전 캐시에만 있다
        ChatMessage first = ChatMessage.create("100000000000000000000001", ROOM_ID, "writer-1", "첫째", LocalDateTime.of(2026, 1, 1, 10, 0));
        ChatMessage second = ChatMessage.create("100000000000000000000002", ROOM_ID, "writer-1", "둘째", LocalDateTime.of(2026, 1, 1, 11, 0));
        masterHashRedisTemplate.opsForZSet().add(CHAT_MESSAGE_INFO.keyFor(ROOM_ID), codec.write(first), first.createdAtEpochMillis());
        masterHashRedisTemplate.opsForZSet().add(CHAT_MESSAGE_INFO.keyFor(ROOM_ID), codec.write(second), second.createdAtEpochMillis());
        ChatMessageCacheMigrationRunner runner = new ChatMessageCacheMigrationRunner(masterHashRedisTemplate, migrateChatMessageCache);

        // when
        runner.run(new DefaultApplicationArguments());
        runner.run(new DefaultApplicationArguments());

        // then
        assertThat(masterHashRedisTemplate.hasKey(CHAT_MESSAGE_INFO.keyFor(ROOM_ID))).isFalse();
        assertThat(masterHashRedisTemplate.opsForZSet().zCard(CHAT_MESSAGE_ORDER.keyFor(ROOM_ID))).isEqualTo(2L);
        assertThat(masterHashRedisTemplate.opsForHash().size(CHAT_MESSAGE_BODY.keyFor(ROOM_ID))).isEqualTo(2L);
        assertThat(cache.listLatestMessages(ROOM_ID, 10)).extracting(ChatMessage::getId)
                .containsExactly(second.getId(), first.getId());
    }
}
