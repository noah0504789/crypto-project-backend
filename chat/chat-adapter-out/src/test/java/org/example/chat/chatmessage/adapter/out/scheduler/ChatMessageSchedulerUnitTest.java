package org.example.chat.chatmessage.adapter.out.scheduler;

import org.example.chat.infra.properties.ChatCacheProperties;
import org.example.common.time.Clock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.example.common.enums.RedisKey.CHAT_MESSAGE_ACCESS_BY_ROOM_INDEX;
import static org.example.common.enums.RedisKey.CHAT_MESSAGE_BODY;
import static org.example.common.enums.RedisKey.CHAT_MESSAGE_ORDER;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class ChatMessageSchedulerUnitTest {

    @Mock
    private RedisTemplate<String, String> redisTemplate;

    @Mock
    private RedisScript<Long> script;

    @Mock
    private Clock clock;

    private static final Duration MESSAGE_RETENTION = Duration.ofDays(7);
    private static final String ROOM_ID = "000000000000000000000001";
    private static final Instant NOW = Instant.parse("2026-01-08T00:00:00Z");
    private static final String CUTOFF = String.valueOf(NOW.minus(MESSAGE_RETENTION).toEpochMilli());
    private static final String BATCH_SIZE = "500";
    private static final List<String> KEYS = List.of(
            CHAT_MESSAGE_ORDER.keyFor(ROOM_ID),
            CHAT_MESSAGE_BODY.keyFor(ROOM_ID),
            CHAT_MESSAGE_ACCESS_BY_ROOM_INDEX.keyFor(ROOM_ID)
    );

    private ChatMessageScheduler sut;

    @BeforeEach
    void setUp() {
        sut = new ChatMessageScheduler(
                redisTemplate,
                clock,
                new ChatCacheProperties(Duration.ofDays(7), MESSAGE_RETENTION),
                script
        );
    }

    @Test
    @DisplayName("접근 기록이 없는 방도 찾도록 순서 키를 훑어 보존 기간 기준으로 정리 스크립트를 실행한다")
    void removeExpiringMessages() {
        // given
        given(clock.now()).willReturn(NOW);
        Cursor<String> cursor = cursorOf(CHAT_MESSAGE_ORDER.keyFor(ROOM_ID));
        given(redisTemplate.scan(any(ScanOptions.class))).willReturn(cursor);
        given(redisTemplate.execute(script, KEYS, CUTOFF, BATCH_SIZE)).willReturn(3L);

        // when
        sut.removeExpiringMessages();

        // then
        ArgumentCaptor<ScanOptions> options = ArgumentCaptor.forClass(ScanOptions.class);
        verify(redisTemplate).scan(options.capture());
        assertThat(options.getValue().getPattern()).isEqualTo(CHAT_MESSAGE_ORDER.keyFor("*"));
        verify(redisTemplate, times(1)).execute(script, KEYS, CUTOFF, BATCH_SIZE);
    }

    @Test
    @DisplayName("묶음이 가득 차게 지워졌으면 같은 방을 이어서 정리한다")
    void removeExpiringMessagesRepeatsWhileBatchIsFull() {
        // given
        given(clock.now()).willReturn(NOW);
        Cursor<String> cursor = cursorOf(CHAT_MESSAGE_ORDER.keyFor(ROOM_ID));
        given(redisTemplate.scan(any(ScanOptions.class))).willReturn(cursor);
        given(redisTemplate.execute(script, KEYS, CUTOFF, BATCH_SIZE)).willReturn(500L, 0L);

        // when
        sut.removeExpiringMessages();

        // then
        verify(redisTemplate, times(2)).execute(script, KEYS, CUTOFF, BATCH_SIZE);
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
