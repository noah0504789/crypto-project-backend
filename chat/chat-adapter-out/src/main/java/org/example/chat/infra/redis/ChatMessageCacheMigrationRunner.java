package org.example.chat.infra.redis;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import java.util.List;

import static org.example.common.enums.RedisKey.CHAT_MESSAGE_BODY;
import static org.example.common.enums.RedisKey.CHAT_MESSAGE_INFO;
import static org.example.common.enums.RedisKey.CHAT_MESSAGE_ORDER;

/**
 * 메시지 캐시를 이전 구조(본문 JSON 을 정렬 집합 멤버로)에서 순서·본문 구조로 옮기는 일회성 전환 작업.
 * 아직 MongoDB 에 저장되지 않은 메시지도 캐시에서 사라지지 않게 기동 때 옮긴다. 이전 키가 없으면 아무것도 하지 않는다.
 * 실패해도 기동은 막지 않는다 — 옮기지 못한 방은 조회 repair 가 MongoDB 에서 다시 채운다. 다음 릴리스에서 제거한다.
 */
@Slf4j
@Component
public class ChatMessageCacheMigrationRunner implements ApplicationRunner {

    private final RedisTemplate<String, String> masterHashRedisTemplate;
    private final RedisScript<Long> migrateChatMessageCache_lua;

    public ChatMessageCacheMigrationRunner(
            @Qualifier("masterHashRedisTemplate") RedisTemplate<String, String> masterHashRedisTemplate,
            @Qualifier("migrateChatMessageCache_lua") RedisScript<Long> migrateChatMessageCache_lua
    ) {
        this.masterHashRedisTemplate = masterHashRedisTemplate;
        this.migrateChatMessageCache_lua = migrateChatMessageCache_lua;
    }

    @Override
    public void run(ApplicationArguments args) {
        int rooms = 0;
        long messages = 0;

        try (Cursor<String> cursor = masterHashRedisTemplate.scan(
                ScanOptions.scanOptions().match(CHAT_MESSAGE_INFO.keyFor("*")).count(100).build()
        )) {
            while (cursor.hasNext()) {
                String legacyKey = cursor.next();
                String roomId = CHAT_MESSAGE_INFO.extractIdentifier(legacyKey);

                Long moved = masterHashRedisTemplate.execute(
                        migrateChatMessageCache_lua,
                        List.of(legacyKey, CHAT_MESSAGE_ORDER.keyFor(roomId), CHAT_MESSAGE_BODY.keyFor(roomId))
                );
                rooms++;
                messages += moved == null ? 0 : moved;
            }
        } catch (RuntimeException e) {
            log.warn("[redis] chat message cache migration stopped. migratedRooms={}, migratedMessages={}", rooms, messages, e);
            return;
        }

        if (rooms > 0) {
            log.info("[redis] chat message cache migrated. rooms={}, messages={}", rooms, messages);
        }
    }
}
