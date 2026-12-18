package org.example.chat.chatmessage.adapter.out.scheduler;

import lombok.extern.slf4j.Slf4j;
import org.example.chat.exception.ChatCacheException;
import org.example.common.time.Clock;
import org.example.chat.infra.properties.ChatCacheProperties;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Set;

import static org.example.common.enums.RedisKey.CHAT_MESSAGE_BODY;
import static org.example.common.enums.RedisKey.CHAT_MESSAGE_ORDER;
import static org.example.common.enums.RedisKey.CHAT_MESSAGE_ACCESS_BY_ROOM_INDEX;

@Slf4j
@Component
public class ChatMessageScheduler {

    private final RedisTemplate<String, String> redisTemplate;
    private final Clock clockService;
    private final ChatCacheProperties chatCacheProperties;

    public ChatMessageScheduler(
            RedisTemplate<String, String> redisTemplate,
            Clock clockService,
            ChatCacheProperties chatCacheProperties) {
        this.redisTemplate = redisTemplate;
        this.clockService = clockService;
        this.chatCacheProperties = chatCacheProperties;
    }

    @Scheduled(cron = "${chat.scheduler.message-cleanup.cron}")
    public void removeExpiringMessages() {
        long ttlMillis = chatCacheProperties.messageRetention().toMillis();

        Instant now = clockService.now();
        long cutoff = now.toEpochMilli() - ttlMillis;

        String messageAccessKeyPattern = CHAT_MESSAGE_ACCESS_BY_ROOM_INDEX.keyFor("*");

        try (Cursor<String> cursor = redisTemplate.scan(
                ScanOptions.scanOptions()
                        .match(messageAccessKeyPattern)
                        .count(100)
                        .build()
        )) {
            while (cursor.hasNext()) {
                String messageAccessKey = cursor.next();

                Set<String> expiredMsgIds = redisTemplate.opsForZSet().rangeByScore(messageAccessKey, 0, cutoff);

                if (expiredMsgIds == null || expiredMsgIds.isEmpty()) {
                    continue;
                }

                // 본문이 ID 로 나뉘어 있어 방 전체를 읽어 대조하지 않고 만료된 ID 만 지운다.
                String roomId = CHAT_MESSAGE_ACCESS_BY_ROOM_INDEX.extractIdentifier(messageAccessKey);
                Object[] ids = expiredMsgIds.toArray();
                redisTemplate.opsForZSet().remove(CHAT_MESSAGE_ORDER.keyFor(roomId), ids);
                redisTemplate.opsForHash().delete(CHAT_MESSAGE_BODY.keyFor(roomId), ids);
                redisTemplate.opsForZSet().remove(messageAccessKey, ids);
            }
        } catch (Exception e) {
            throw new ChatCacheException("Failed to remove expiring messages from cache", e);
        }
    }
}
