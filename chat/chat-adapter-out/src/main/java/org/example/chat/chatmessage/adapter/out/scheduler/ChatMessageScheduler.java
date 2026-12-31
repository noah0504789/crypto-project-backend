package org.example.chat.chatmessage.adapter.out.scheduler;

import lombok.extern.slf4j.Slf4j;
import org.example.chat.exception.ChatCacheException;
import org.example.common.time.Clock;
import org.example.chat.infra.properties.ChatCacheProperties;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

import static org.example.common.enums.RedisKey.CHAT_MESSAGE_BODY;
import static org.example.common.enums.RedisKey.CHAT_MESSAGE_ORDER;
import static org.example.common.enums.RedisKey.CHAT_MESSAGE_ACCESS_BY_ROOM_INDEX;

@Slf4j
@Component
public class ChatMessageScheduler {

    // 메시지가 많은 방 하나가 Redis 를 오래 붙잡지 않게 나눠 지운다.
    private static final int CLEANUP_BATCH_SIZE = 500;

    private final RedisTemplate<String, String> redisTemplate;
    private final Clock clockService;
    private final ChatCacheProperties chatCacheProperties;
    private final RedisScript<Long> removeExpiredChatMessages_lua;

    public ChatMessageScheduler(
            RedisTemplate<String, String> redisTemplate,
            Clock clockService,
            ChatCacheProperties chatCacheProperties,
            @Qualifier("removeExpiredChatMessages_lua") RedisScript<Long> removeExpiredChatMessages_lua) {
        this.redisTemplate = redisTemplate;
        this.clockService = clockService;
        this.chatCacheProperties = chatCacheProperties;
        this.removeExpiredChatMessages_lua = removeExpiredChatMessages_lua;
    }

    @Scheduled(cron = "${chat.scheduler.message-cleanup.cron}")
    public void removeExpiringMessages() {
        long ttlMillis = chatCacheProperties.messageRetention().toMillis();

        Instant now = clockService.now();
        long cutoff = now.toEpochMilli() - ttlMillis;

        // 접근 기록이 없는 방도 정리하려고 접근 기록 키가 아니라 순서 키를 훑는다.
        try (Cursor<String> cursor = redisTemplate.scan(
                ScanOptions.scanOptions()
                        .match(CHAT_MESSAGE_ORDER.keyFor("*"))
                        .count(100)
                        .build()
        )) {
            while (cursor.hasNext()) {
                removeExpiredMessages(CHAT_MESSAGE_ORDER.extractIdentifier(cursor.next()), cutoff);
            }
        } catch (Exception e) {
            throw new ChatCacheException("Failed to remove expiring messages from cache", e);
        }
    }

    private void removeExpiredMessages(String roomId, long cutoff) {
        List<String> keys = List.of(
                CHAT_MESSAGE_ORDER.keyFor(roomId),
                CHAT_MESSAGE_BODY.keyFor(roomId),
                CHAT_MESSAGE_ACCESS_BY_ROOM_INDEX.keyFor(roomId)
        );

        Long removed;
        do {
            removed = redisTemplate.execute(removeExpiredChatMessages_lua, keys, String.valueOf(cutoff), String.valueOf(CLEANUP_BATCH_SIZE));
        } while (removed != null && removed == CLEANUP_BATCH_SIZE);
    }
}
