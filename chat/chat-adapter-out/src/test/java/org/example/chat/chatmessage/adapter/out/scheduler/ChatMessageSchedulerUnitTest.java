package org.example.chat.chatmessage.adapter.out.scheduler;

import org.example.chat.infra.properties.ChatCacheProperties;
import org.example.common.time.Clock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.ZSetOperations;

import java.time.Duration;
import java.time.Instant;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.example.common.enums.RedisKey.CHAT_MESSAGE_ACCESS_BY_ROOM_INDEX;
import static org.example.common.enums.RedisKey.CHAT_MESSAGE_BODY;
import static org.example.common.enums.RedisKey.CHAT_MESSAGE_ORDER;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class ChatMessageSchedulerUnitTest {

    @Mock
    private RedisTemplate<String, String> redisTemplate;

    @Mock
    private ZSetOperations<String, String> zSetOps;

    @Mock
    private HashOperations<String, Object, Object> hashOps;

    @Mock
    private Clock clock;

    private static final Duration MESSAGE_RETENTION = Duration.ofDays(7);
    private static final String ROOM_ID = "000000000000000000000001";
    private static final String EXPIRED_MESSAGE_ID = "100000000000000000000001";
    private static final Instant NOW = Instant.parse("2026-01-08T00:00:00Z");

    private ChatMessageScheduler sut;

    @BeforeEach
    void setUp() {
        sut = new ChatMessageScheduler(
                redisTemplate,
                clock,
                new ChatCacheProperties(Duration.ofDays(7), MESSAGE_RETENTION)
        );
    }

    @Test
    @DisplayName("접근 기록 기준으로 만료된 ID 만 순서·본문·접근 기록에서 지운다(방 전체를 읽지 않는다)")
    void removeExpiringMessages() {
        // given
        String messageAccessKey = CHAT_MESSAGE_ACCESS_BY_ROOM_INDEX.keyFor(ROOM_ID);
        long cutoff = NOW.toEpochMilli() - MESSAGE_RETENTION.toMillis();
        given(clock.now()).willReturn(NOW);
        Cursor<String> cursor = cursorOf(messageAccessKey);
        given(redisTemplate.scan(any(ScanOptions.class))).willReturn(cursor);
        given(redisTemplate.opsForZSet()).willReturn(zSetOps);
        given(redisTemplate.<Object, Object>opsForHash()).willReturn(hashOps);
        given(zSetOps.rangeByScore(messageAccessKey, 0, cutoff)).willReturn(Set.of(EXPIRED_MESSAGE_ID));

        // when
        sut.removeExpiringMessages();

        // then
        verify(zSetOps).remove(CHAT_MESSAGE_ORDER.keyFor(ROOM_ID), EXPIRED_MESSAGE_ID);
        verify(hashOps).delete(CHAT_MESSAGE_BODY.keyFor(ROOM_ID), EXPIRED_MESSAGE_ID);
        verify(zSetOps).remove(messageAccessKey, EXPIRED_MESSAGE_ID);
        verify(zSetOps, never()).range(any(), any(Long.class), any(Long.class));
    }

    @Test
    @DisplayName("만료 메시지가 없으면 삭제 작업을 하지 않는다")
    void removeExpiringMessagesWithoutExpiredMessages() {
        // given
        String messageAccessKey = CHAT_MESSAGE_ACCESS_BY_ROOM_INDEX.keyFor(ROOM_ID);
        long cutoff = NOW.toEpochMilli() - MESSAGE_RETENTION.toMillis();
        given(clock.now()).willReturn(NOW);
        Cursor<String> cursor = cursorOf(messageAccessKey);
        given(redisTemplate.scan(any(ScanOptions.class))).willReturn(cursor);
        given(redisTemplate.opsForZSet()).willReturn(zSetOps);
        given(zSetOps.rangeByScore(messageAccessKey, 0, cutoff)).willReturn(Set.of());

        // when
        sut.removeExpiringMessages();

        // then
        verify(zSetOps, never()).remove(any(), any(Object[].class));
    }

    @Test
    @DisplayName("scan 중 예외가 발생하면 RuntimeException으로 감싼다")
    void removeExpiringMessagesThrowsRuntimeException() {
        // given
        given(clock.now()).willReturn(NOW);
        given(redisTemplate.scan(any(ScanOptions.class)))
                .willThrow(new RuntimeException("redis scan failed"));

        // when & then
        assertThatThrownBy(() -> sut.removeExpiringMessages())
                .isInstanceOf(RuntimeException.class)
                .hasCauseInstanceOf(RuntimeException.class);
    }

    @SuppressWarnings("unchecked")
    private Cursor<String> cursorOf(String value) {
        Cursor<String> cursor = mock(Cursor.class);

        given(cursor.hasNext()).willReturn(true, false);
        given(cursor.next()).willReturn(value);

        return cursor;
    }
}
