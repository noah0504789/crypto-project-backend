package org.example.chat.chatmessage.adapter.out.cache;

import lombok.extern.slf4j.Slf4j;
import org.example.chat.chatmessage.application.port.out.ChatMessageCachePort;
import org.example.chat.chatmessage.domain.model.ChatMessage;
import org.example.common.redis.failover.CacheFailOpen;
import org.example.common.time.Clock;
import org.example.common.redis.codec.RedisValueCodec;
import org.springframework.beans.factory.annotation.Qualifier;
import org.example.chat.exception.ChatCacheException;
import org.example.chat.exception.TemporaryChatCacheException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.RedisSystemException;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Repository;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

import static org.example.common.enums.RedisKey.*;

@Slf4j
@Repository
public class RedisChatMessageAdapter implements ChatMessageCachePort {

    // 저장 요청의 커밋과 그 뒤 캐시 반영 사이는 짧다. 게이트웨이 저장 deadline 과 삭제 재시도를 넉넉히 덮는 길이다.
    private static final Duration DELETED_MARKER_TTL = Duration.ofMinutes(10);

    private final RedisTemplate<String, String> masterHashRedisTemplate;
    private final RedisValueCodec<ChatMessage> redisChatMessageCodec;
    private final RedisScript<Boolean> storeChatMessage_lua;
    private final RedisScript<Boolean> warmUpChatMessageList_lua;
    private final RedisScript<Long> deleteChatMessage_lua;
    private final RedisScript<List> listLatestChatMessages_lua;
    private final RedisScript<List> listChatMessagesBefore_lua;
    private final Clock clock;

    public RedisChatMessageAdapter(
            @Qualifier("masterHashRedisTemplate") RedisTemplate<String, String> masterHashRedisTemplate,
            @Qualifier("redisChatMessageCodec") RedisValueCodec<ChatMessage> redisChatMessageCodec,
            @Qualifier("storeChatMessage_lua") RedisScript<Boolean> storeChatMessage_lua,
            @Qualifier("warmUpChatMessageList_lua") RedisScript<Boolean> warmUpChatMessageList_lua,
            @Qualifier("deleteChatMessage_lua") RedisScript<Long> deleteChatMessage_lua,
            @Qualifier("listLatestChatMessages_lua") RedisScript<List> listLatestChatMessages_lua,
            @Qualifier("listChatMessagesBefore_lua") RedisScript<List> listChatMessagesBefore_lua,
            Clock clock
    ) {
        this.masterHashRedisTemplate = masterHashRedisTemplate;
        this.redisChatMessageCodec = redisChatMessageCodec;
        this.storeChatMessage_lua = storeChatMessage_lua;
        this.warmUpChatMessageList_lua = warmUpChatMessageList_lua;
        this.deleteChatMessage_lua = deleteChatMessage_lua;
        this.listLatestChatMessages_lua = listLatestChatMessages_lua;
        this.listChatMessagesBefore_lua = listChatMessagesBefore_lua;
        this.clock = clock;
    }

    @Override
    @CacheFailOpen
    public List<ChatMessage> listLatestMessages(String roomId, int limit) {
        List<Object> bodies = masterHashRedisTemplate.execute(
                listLatestChatMessages_lua,
                messageKeys(roomId),
                String.valueOf(limit),
                String.valueOf(clock.nowMs())
        );

        return readBodies(bodies);
    }

    @Override
    @CacheFailOpen
    public List<ChatMessage> listMessagesBefore(String roomId, String lastMsgId, Long lastCreatedAtMs, int limit) {
        List<Object> bodies = masterHashRedisTemplate.execute(
                listChatMessagesBefore_lua,
                messageKeys(roomId),
                lastMsgId,
                String.valueOf(lastCreatedAtMs),
                String.valueOf(limit),
                String.valueOf(clock.nowMs())
        );

        return readBodies(bodies);
    }

    // 조회 Lua 가 읽은 메시지의 접근 기록(7일 정리 기준)도 같은 원자 단위로 남긴다.
    private static List<String> messageKeys(String roomId) {
        return List.of(
                CHAT_MESSAGE_ORDER.keyFor(roomId),
                CHAT_MESSAGE_BODY.keyFor(roomId),
                CHAT_MESSAGE_ACCESS_BY_ROOM_INDEX.keyFor(roomId)
        );
    }

    // 순서 목록에 있어도 그 사이 삭제로 본문이 빠졌을 수 있어 비어 있는 본문은 건너뛴다.
    private List<ChatMessage> readBodies(List<Object> bodies) {
        if (bodies == null) {
            return List.of();
        }

        return bodies.stream()
                .filter(Objects::nonNull)
                .map(body -> redisChatMessageCodec.read((String) body))
                .toList();
    }

    @Override
    public void save(ChatMessage message) {
        String id = message.getId();
        String roomId = message.getRoomId();
        Instant createdAt = message.createdAtInstant();
        long createdMs = message.createdAtEpochMillis();
        String content = message.getContent();
        String writerId = message.getWriterId();

        // 멤버별 정렬 점수는 여기서 갱신하지 않는다. 방을 dirty 로 표시하면 projector 가
        // 방 단위로 한 번에 반영한다(→ ChatRoomActivityProjectionPort).
        List<String> keys = List.of(
                CHAT_MESSAGE_ORDER.keyFor(roomId),
                CHAT_MESSAGE_BODY.keyFor(roomId),
                CHAT_MESSAGE_ACCESS_BY_ROOM_INDEX.keyFor(roomId),
                CHAT_ROOM_INFO.keyFor(roomId),
                CHAT_ROOM_LAST_READ_SEQ.keyFor(roomId),
                CHAT_ROOM_ACTIVITY_RECENT_INDEX.keyFor(),
                CHAT_ROOM_ACTIVE_BY_MEMBER_INDEX.keyFor(writerId),
                CHAT_MESSAGE_DELETED.keyFor(id)
        );

        List<String> args = new ArrayList<>();
        args.add(id);
        args.add(roomId);
        args.add(createdAt.toString());
        args.add(String.valueOf(createdMs));
        args.add(content);
        args.add(writerId);
        args.add(redisChatMessageCodec.write(message));

        if (!masterHashRedisTemplate.execute(storeChatMessage_lua, keys, args.toArray())) {
            throw new ChatCacheException("[redis] chatmessage save failed!");
        }
    }

    @Override
    public void refill(ChatMessage message, boolean stored) {
        try {
            save(message);

            if (stored) {
                masterHashRedisTemplate.unlink(CHAT_ROOM_INFO.keyFor(message.getRoomId()));
            }
        } catch (RedisConnectionFailureException | RedisSystemException | QueryTimeoutException e) {
            throw new TemporaryChatCacheException("[redis] chatmessage refill failed. messageId=" + message.getId(), e);
        }
    }

    @Override
    public void warmUpList(List<ChatMessage> messages, String roomId) {
        List<String> keys = new ArrayList<>();
        keys.add(CHAT_MESSAGE_ORDER.keyFor(roomId));
        keys.add(CHAT_MESSAGE_BODY.keyFor(roomId));
        List<String> args = new ArrayList<>();
        args.add(messages.size()+"");

        for (ChatMessage msg : messages) {
            keys.add(CHAT_MESSAGE_DELETED.keyFor(msg.getId()));
            args.add(String.valueOf(msg.createdAtEpochMillis()));
            args.add(msg.getId());
            args.add(redisChatMessageCodec.write(msg));
        }

        if (!masterHashRedisTemplate.execute(warmUpChatMessageList_lua, keys, args.toArray())) {
            throw new ChatCacheException("[redis] chatmessage warmUpMessages failed!");
        }
    }

    @Override
    public void hardDelete(String id, String roomId, long fallbackMsgCreatedAtMs) {
        List<String> keys = List.of(
                CHAT_MESSAGE_ORDER.keyFor(roomId),
                CHAT_MESSAGE_BODY.keyFor(roomId),
                CHAT_MESSAGE_ACCESS_BY_ROOM_INDEX.keyFor(roomId),
                CHAT_ROOM_INFO.keyFor(roomId),
                CHAT_ROOM_ACTIVITY_RECENT_INDEX.keyFor(),
                CHAT_MESSAGE_DELETED.keyFor(id)
        );

        // 삭제 뒤 정렬 점수 보정은 projector 에 맡긴다. 남은 최신 메시지 기준으로 다시 계산된다.
        Object[] args = {id, roomId, String.valueOf(fallbackMsgCreatedAtMs), String.valueOf(DELETED_MARKER_TTL.toSeconds())};

        Long result = masterHashRedisTemplate.execute(deleteChatMessage_lua, keys, args);

        if (result == 1L) {
            log.info("[redis] chatmessage delete applied. messageId={}, roomId={}", id, roomId);
            return;
        }

        if (result == 2L) {
            log.info("[redis] chatmessage delete skipped. not in cache. messageId={}, roomId={}", id, roomId);
            return;
        }

        throw new ChatCacheException("[redis] chatmessage delete failed! unknown result=" + result);
    }
}
