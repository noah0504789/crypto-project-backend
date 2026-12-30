package org.example.chat.chatmessage.adapter.out.cache;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.example.chat.chatmessage.domain.model.ChatMessage;
import org.example.chat.exception.TemporaryChatCacheException;
import org.example.common.time.Clock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.RedisSystemException;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

class RedisChatMessageAdapterUnitTest {

    static Stream<RuntimeException> redisFailures() {
        return Stream.of(
                new RedisConnectionFailureException("connection refused"),
                new QueryTimeoutException("command timed out"),
                new RedisSystemException("CLUSTERDOWN", new RuntimeException())
        );
    }

    @ParameterizedTest
    @MethodSource("redisFailures")
    @DisplayName("채우기 중 Redis 장애는 다시 시도할 일시 장애로 바꾼다")
    @SuppressWarnings("unchecked")
    void refillTranslatesRedisFailure(RuntimeException failure) {
        // given
        RedisTemplate<String, String> template = mock(RedisTemplate.class);
        RedisScript<Boolean> storeScript = mock(RedisScript.class);
        given(template.execute(any(RedisScript.class), anyList(), any(Object[].class))).willThrow(failure);
        RedisChatMessageAdapter sut = new RedisChatMessageAdapter(
                template,
                new RedisChatMessageCodec(new ObjectMapper().registerModule(new JavaTimeModule())),
                storeScript,
                mock(RedisScript.class),
                mock(RedisScript.class),
                (RedisScript<List>) mock(RedisScript.class),
                (RedisScript<List>) mock(RedisScript.class),
                mock(Clock.class)
        );
        ChatMessage message = ChatMessage.rehydrate(
                "100000000000000000000001", "000000000000000000000001", "writer-1", "hello", Instant.parse("2026-01-01T01:00:00Z"));

        // when & then
        assertThatThrownBy(() -> sut.refill(message, true))
                .isInstanceOf(TemporaryChatCacheException.class)
                .hasCause(failure);
    }
}
