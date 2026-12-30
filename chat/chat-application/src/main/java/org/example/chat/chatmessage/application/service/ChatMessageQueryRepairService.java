package org.example.chat.chatmessage.application.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.chat.cache.application.port.out.CacheRepairPort;
import org.example.chat.chatmessage.application.port.out.ChatMessageCachePort;
import org.example.chat.chatmessage.application.port.out.ChatMessagePersistencePort;
import org.example.chat.chatmessage.application.service.query.ListChatMessagesQuery;
import org.example.chat.chatmessage.domain.model.ChatMessage;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

@Slf4j
@Service
@RequiredArgsConstructor
public class ChatMessageQueryRepairService {

    private static final Comparator<ChatMessage> LATEST_FIRST = Comparator.comparingLong(ChatMessage::createdAtEpochMillis)
            .thenComparing(ChatMessage::getId)
            .reversed();

    private final ChatMessageCachePort cache;
    private final ChatMessagePersistencePort persistence;
    private final CacheRepairPort cacheRepair;

    public List<ChatMessage> repairLatest(String roomId, int limit) {
        return cacheRepair.repair(
                "chatmessage:listLatest:" + roomId + ":" + limit,
                () -> repairCachedMessages(
                        roomId,
                        limit,
                        cache.listLatestMessages(roomId, limit),
                        () -> persistence.listLatestMessages(roomId, limit)
                )
        );
    }

    public List<ChatMessage> repairPrev(ListChatMessagesQuery query) {
        return cacheRepair.repair(
                "chatmessage:listPrev:" + query.roomId() + ":" + query.lastMsgId() + ":" + query.cursorCreatedAtMs() + ":" + query.limit(),
                () -> repairCachedMessages(
                        query.roomId(),
                        query.limit(),
                        cache.listMessagesBefore(query.roomId(), query.lastMsgId(), query.cursorCreatedAtMs(), query.limit()),
                        () -> persistence.listMessagesBefore(query.roomId(), query.lastMsgId(), query.cursorCreatedAtMs(), query.limit())
                )
        );
    }

    private List<ChatMessage> repairCachedMessages(String roomId, int limit, List<ChatMessage> cached, Supplier<List<ChatMessage>> storedLoader) {
        if (cached.size() >= limit) {
            return cached;
        }

        List<ChatMessage> stored = storedLoader.get();

        if (!stored.isEmpty()) {
            warmUpListSafely(stored, roomId);
        }

        return cached.isEmpty() ? stored : merge(cached, stored, limit);
    }

    // 방금 보낸 메시지는 본문이 저장되기 전까지 캐시에만 있어 MongoDB 결과로 바꾸지 않고 합친다.
    private static List<ChatMessage> merge(List<ChatMessage> cached, List<ChatMessage> stored, int limit) {
        Map<String, ChatMessage> messagesById = new HashMap<>();
        stored.forEach(message -> messagesById.put(message.getId(), message));
        cached.forEach(message -> messagesById.put(message.getId(), message));

        return messagesById.values().stream()
                .sorted(LATEST_FIRST)
                .limit(limit)
                .toList();
    }

    private void warmUpListSafely(List<ChatMessage> messages, String roomId) {
        try {
            cache.warmUpList(messages, roomId);
        } catch (RuntimeException e) {
            log.warn(
                    "[cache] chatmessage warmUpList failed. roomId={}, size={}",
                    roomId,
                    messages == null ? 0 : messages.size(),
                    e
            );
        }
    }
}
