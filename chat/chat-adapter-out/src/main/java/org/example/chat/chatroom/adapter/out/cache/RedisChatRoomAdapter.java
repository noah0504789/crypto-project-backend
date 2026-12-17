package org.example.chat.chatroom.adapter.out.cache;

import lombok.extern.slf4j.Slf4j;
import org.example.chat.chatmessage.domain.model.ChatMessage;
import org.example.chat.chatroom.application.service.result.ChatRoomCacheLookupResult;
import org.example.chat.chatroom.application.port.out.ChatRoomCachePort;
import org.example.chat.chatroom.domain.model.ChatRoom;
import org.example.chat.chatroom.domain.model.ChatRoomCategory;
import org.example.common.redis.failover.CacheFailOpen;
import org.example.chat.infra.properties.ChatCacheProperties;
import org.example.chat.infra.redis.RedisCollectionRegistry;
import org.example.common.redis.codec.RedisHashCodec;
import org.example.common.redis.operation.StringRedisHashOperations;
import org.example.common.redis.codec.RedisValueCodec;
import org.springframework.beans.factory.annotation.Qualifier;
import org.example.chat.exception.ChatCacheException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.RedisSystemException;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Repository;

import java.util.*;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static org.example.common.enums.RedisKey.*;

@Slf4j
@Repository
public class RedisChatRoomAdapter implements ChatRoomCachePort {

    private final String chatRoomCacheTtlSeconds;
    private final RedisTemplate<String, String> masterHashRedisTemplate;
    private final RedisTemplate<String, String> replicaHashRedisTemplate;
    private final StringRedisHashOperations hash;
    private final RedisHashCodec<RedisChatRoom> redisChatRoomCodec;
    private final RedisValueCodec<ChatMessage> redisChatMessageCodec;
    private final RedisCollectionRegistry registry;
    private final RedisScript<Boolean> warmUpChatRoom_lua;
    private final RedisScript<Boolean> warmUpChatRoomList_lua;
    private final RedisScript<Long> leaveChatRoom_lua;
    private final RedisScript<Boolean> deleteChatRoom_lua;
    private final RedisScript<Boolean> invalidateChatRoomActivity_lua;
    private final RedisScript<Boolean> invalidateChatRoom_lua;
    private final RedisScript<Long> addPopularChatRoom_lua;
    private final RedisScript<Boolean> rebuildPopularRoomIndex_lua;
    private final RedisScript<Boolean> updateChatRoomLastReadSeq_lua;
    private final RedisScript<Boolean> rebuildMyActiveRoomIndex_lua;

    public RedisChatRoomAdapter(
            @Qualifier("masterHashRedisTemplate") RedisTemplate<String, String> masterHashRedisTemplate,
            @Qualifier("replicaHashRedisTemplate") RedisTemplate<String, String> replicaHashRedisTemplate,
            StringRedisHashOperations hash,
            @Qualifier("redisChatRoomCodec") RedisHashCodec<RedisChatRoom> redisChatRoomCodec,
            @Qualifier("redisChatMessageCodec") RedisValueCodec<ChatMessage> redisChatMessageCodec,
            RedisCollectionRegistry registry,
            @Qualifier("warmUpChatRoom_lua") RedisScript<Boolean> warmUpChatRoom_lua,
            @Qualifier("warmUpChatRoomList_lua") RedisScript<Boolean> warmUpChatRoomList_lua,
            @Qualifier("leaveChatRoom_lua") RedisScript<Long> leaveChatRoom_lua,
            @Qualifier("deleteChatRoom_lua") RedisScript<Boolean> deleteChatRoom_lua,
            @Qualifier("invalidateChatRoomActivity_lua") RedisScript<Boolean> invalidateChatRoomActivity_lua,
            @Qualifier("invalidateChatRoom_lua") RedisScript<Boolean> invalidateChatRoom_lua,
            @Qualifier("addPopularChatRoom_lua") RedisScript<Long> addPopularChatRoom_lua,
            @Qualifier("rebuildPopularRoomIndex_lua") RedisScript<Boolean> rebuildPopularRoomIndex_lua,
            @Qualifier("updateChatRoomLastReadSeq_lua") RedisScript<Boolean> updateChatRoomLastReadSeq_lua,
            @Qualifier("rebuildMyActiveRoomIndex_lua") RedisScript<Boolean> rebuildMyActiveRoomIndex_lua,
            ChatCacheProperties chatCacheProperties
    ) {
        this.chatRoomCacheTtlSeconds = chatCacheProperties.roomTtlSeconds();
        this.masterHashRedisTemplate = masterHashRedisTemplate;
        this.replicaHashRedisTemplate = replicaHashRedisTemplate;
        this.hash = hash;
        this.redisChatRoomCodec = redisChatRoomCodec;
        this.redisChatMessageCodec = redisChatMessageCodec;
        this.registry = registry;
        this.warmUpChatRoom_lua = warmUpChatRoom_lua;
        this.warmUpChatRoomList_lua = warmUpChatRoomList_lua;
        this.leaveChatRoom_lua = leaveChatRoom_lua;
        this.deleteChatRoom_lua = deleteChatRoom_lua;
        this.invalidateChatRoomActivity_lua = invalidateChatRoomActivity_lua;
        this.invalidateChatRoom_lua = invalidateChatRoom_lua;
        this.addPopularChatRoom_lua = addPopularChatRoom_lua;
        this.rebuildPopularRoomIndex_lua = rebuildPopularRoomIndex_lua;
        this.updateChatRoomLastReadSeq_lua = updateChatRoomLastReadSeq_lua;
        this.rebuildMyActiveRoomIndex_lua = rebuildMyActiveRoomIndex_lua;
    }

    @Override
    public ChatRoomCacheLookupResult listPopularRooms(ChatRoomCategory category, int limit) {
        String key = CHAT_ROOM_POPULAR_BY_CATEGORY_INDEX.keyFor(category.name());
        return lookupByOrderedIds(readIndexSafely(key, () -> registry.getReplicaZSet(key)
                .reverseRange(0, limit - 1).stream().filter(Objects::nonNull).toList()));
    }

    @Override
    public ChatRoomCacheLookupResult listPopularRoomsAfter(ChatRoomCategory category, String lastRoomId, Long lastPopularity, int limit) {
        String key = CHAT_ROOM_POPULAR_BY_CATEGORY_INDEX.keyFor(category.name());
        return lookupByOrderedIds(readIndexSafely(key, () -> readIndexAfter(
                replicaHashRedisTemplate.opsForZSet(), key, lastRoomId, lastPopularity, limit)));
    }

    @Override
    public ChatRoomCacheLookupResult listLatestActiveRooms(String memberId, int limit) {
        String key = CHAT_ROOM_ACTIVE_BY_MEMBER_INDEX.keyFor(memberId);
        return lookupByOrderedIds(readIndexSafely(key, () -> registry.getMasterZSet(key)
                .reverseRange(0, limit - 1).stream().filter(Objects::nonNull).toList()));
    }

    @Override
    public ChatRoomCacheLookupResult listActiveRoomsBefore(String memberId, String lastRoomId, Long lastScore, int limit) {
        String key = CHAT_ROOM_ACTIVE_BY_MEMBER_INDEX.keyFor(memberId);
        return lookupByOrderedIds(readIndexSafely(key, () -> readIndexAfter(
                masterHashRedisTemplate.opsForZSet(), key, lastRoomId, lastScore, limit)));
    }

    private List<String> readIndexAfter(
            ZSetOperations<String, String> zSet, String key, String lastRoomId, long lastScore, int limit
    ) {
        double score = lastScore;
        Stream<String> lowerScores = zSet.reverseRangeByScore(
                key, Double.NEGATIVE_INFINITY, Math.nextDown(score), 0L, limit
        ).stream();
        Stream<String> tiedScores = zSet.reverseRangeByScoreWithScores(
                key, score, score, 0L, limit * 2
        ).stream()
                .map(ZSetOperations.TypedTuple::getValue)
                .filter(Objects::nonNull)
                .filter(roomId -> roomId.compareTo(lastRoomId) < 0);

        return Stream.concat(tiedScores, lowerScores)
                .filter(Objects::nonNull)
                .limit(limit)
                .toList();
    }

    private List<String> readIndexSafely(String key, Supplier<List<String>> read) {
        try {
            return read.get();
        } catch (RedisConnectionFailureException | RedisSystemException | QueryTimeoutException e) {
            log.warn("[cache] room index lookup failed. key={}", key, e);
            return List.of();
        }
    }

    @Override
    @CacheFailOpen
    public Optional<ChatRoom> findById(String id) {
        String infoKey = CHAT_ROOM_INFO.keyFor(id);

        return Optional.ofNullable(hash.find(infoKey))
                .filter(map -> !map.isEmpty())
                .map(redisChatRoomCodec::read)
                .map(redisRoom -> {
                    ChatMessage latest = findLastMessage(id).orElse(null);
                    return ChatRoom.rehydrateWithLatest(
                            redisRoom.getId(),
                            redisRoom.getHostId(),
                            redisRoom.getTitle(),
                            redisRoom.getDescription(),
                            redisRoom.getCategory(),
                            redisRoom.getMemberIds(),
                            redisRoom.getMsgCnt(),
                            redisRoom.getLastMsgSeq(),
                            latest,
                            redisRoom.createdAtLocalDateTime()
                    );
                });
    }

    @Override
    @CacheFailOpen
    public Optional<Long> getLastReadSeq(String roomId, String memberId) {
        String lastReadKey = CHAT_ROOM_LAST_READ_SEQ.keyFor(roomId);
        String lastReadSeq = hash.findField(lastReadKey, memberId);

        return lastReadSeq == null || lastReadSeq.isBlank() ? Optional.empty() : Optional.of(Long.parseLong(lastReadSeq));
    }

    @Override
    public void warmUp(ChatRoom domain) {
        String id = domain.getId();
        ChatRoomCategory category = domain.getCategory();

        String infoKey = CHAT_ROOM_INFO.keyFor(id);
        String topKey = CHAT_ROOM_POPULAR_BY_CATEGORY_INDEX.keyFor(category.name());
        List<String> keys = List.of(infoKey, topKey);

        List<String> args = new ArrayList<>();
        args.add(id);
        args.add(String.valueOf(domain.popularity()));

        List<String> infoArgs = toRoomInfoArgs(domain);
        args.add(String.valueOf(infoArgs.size() / 2));
        args.addAll(infoArgs);
        args.add(chatRoomCacheTtlSeconds);

        if (!masterHashRedisTemplate.execute(warmUpChatRoom_lua, keys, args.toArray())) {
            throw new ChatCacheException("[redis] chatroom warmUp() failed!");
        }
    }

    @Override
    public void warmUpList(List<ChatRoom> rooms) {
        List<String> keys = new ArrayList<>();
        List<String> args = new ArrayList<>();

        args.add(String.valueOf(rooms.size()));

        for (ChatRoom domain : rooms) {
            String id = domain.getId();
            ChatRoomCategory category = domain.getCategory();

            String infoKey = CHAT_ROOM_INFO.keyFor(id);
            String topKey = CHAT_ROOM_POPULAR_BY_CATEGORY_INDEX.keyFor(category.name());
            Collections.addAll(keys, infoKey, topKey);

            args.add(id);
            args.add(String.valueOf(domain.popularity()));

            List<String> infoArgs = toRoomInfoArgs(domain);
            args.add(String.valueOf(infoArgs.size() / 2));
            args.addAll(infoArgs);
            args.add(chatRoomCacheTtlSeconds);
        }

        if (!masterHashRedisTemplate.execute(warmUpChatRoomList_lua, keys, args.toArray())) {
            throw new ChatCacheException("[redis] chatroom warmUpList() failed!");
        }
    }

    @Override
    public void rebuildPopularIndex(ChatRoomCategory category, List<ChatRoom> rooms) {
        String popularKey = CHAT_ROOM_POPULAR_BY_CATEGORY_INDEX.keyFor(category.name());

        List<String> keys = List.of(popularKey);

        List<String> args = new ArrayList<>();
        args.add(chatRoomCacheTtlSeconds);
        args.add(String.valueOf(rooms.size()));

        for (ChatRoom room : rooms) {
            args.add(String.valueOf(room.popularity()));
            args.add(room.getId());
        }

        if (!masterHashRedisTemplate.execute(rebuildPopularRoomIndex_lua, keys, args.toArray())) {
            throw new ChatCacheException("[redis] chatroom rebuildPopularIndex() failed!");
        }
    }

    @Override
    public void rebuildActiveIndex(String memberId, Map<String, Long> roomIdToScore) {
        String recentRoomKey = CHAT_ROOM_ACTIVE_BY_MEMBER_INDEX.keyFor(memberId);

        List<String> keys = List.of(recentRoomKey);

        List<String> args = new ArrayList<>();
        args.add(String.valueOf(roomIdToScore.size()));
        roomIdToScore.forEach((roomId, score) -> {
            args.add(String.valueOf(score));
            args.add(roomId);
        });

        if (!masterHashRedisTemplate.execute(rebuildMyActiveRoomIndex_lua, keys, args.toArray())) {
            throw new ChatCacheException("[redis] chatroom rebuildActiveIndex() failed!");
        }
    }

    @Override
    public OptionalLong leaveMembership(String id, String memberId) {
        String infoKey = CHAT_ROOM_INFO.keyFor(id);
        String lastReadKey = CHAT_ROOM_LAST_READ_SEQ.keyFor(id);
        String recentRoomKey = CHAT_ROOM_ACTIVE_BY_MEMBER_INDEX.keyFor(memberId);

        List<String> keys = List.of(infoKey, lastReadKey, recentRoomKey);
        List<String> args = List.of(id, memberId);

        Long remainingCount = masterHashRedisTemplate.execute(leaveChatRoom_lua, keys, args.toArray());
        if (remainingCount == null || remainingCount < -1) {
            throw new ChatCacheException("[redis] chatroom leave() has no usable membership cache. roomId=" + id);
        }

        return remainingCount == -1 ? OptionalLong.empty() : OptionalLong.of(remainingCount);
    }

    @Override
    public void deleteRoom(String id, ChatRoomCategory category, String title, Set<String> memberIds) {
        List<String> keys = new ArrayList<>();

        String messageKey = CHAT_MESSAGE_INFO.keyFor(id);
        String messageAccessKey = CHAT_MESSAGE_ACCESS_BY_ROOM_INDEX.keyFor(id);
        String roomInfoKey = CHAT_ROOM_INFO.keyFor(id);
        String roomLastReadKey = CHAT_ROOM_LAST_READ_SEQ.keyFor(id);
        String roomTopKey = CHAT_ROOM_POPULAR_BY_CATEGORY_INDEX.keyFor(category.name());
        Collections.addAll(keys, messageKey, messageAccessKey, roomInfoKey, roomLastReadKey, roomTopKey);

        memberIds.stream()
                .map(CHAT_ROOM_ACTIVE_BY_MEMBER_INDEX::keyFor)
                .forEach(keys::add);

        if (!masterHashRedisTemplate.execute(deleteChatRoom_lua, keys, id)) {
            throw new ChatCacheException("[redis] chatroom delete() failed!");
        }
    }

    @Override
    public void updateLastReadSeq(String id, String memberId, Long lastReadSeq) {
        String lastReadKey = CHAT_ROOM_LAST_READ_SEQ.keyFor(id);

        List<String> keys = List.of(lastReadKey);
        List<String> args = List.of(memberId, String.valueOf(lastReadSeq == null ? 0L : lastReadSeq));

        if (!masterHashRedisTemplate.execute(updateChatRoomLastReadSeq_lua, keys, args.toArray())) {
            throw new ChatCacheException("[redis] chatroom updateLastReadSeq() failed!");
        }
    }

    @Override
    public void updateActivityScore(String id, String memberId, Long score) {
        String recentRoomKey = CHAT_ROOM_ACTIVE_BY_MEMBER_INDEX.keyFor(memberId);
        registry.getMasterZSet(recentRoomKey).add(id, score);
    }

    @Override
    public void invalidateMembershipActivity(String id, String memberId) {
        String lastReadKey = CHAT_ROOM_LAST_READ_SEQ.keyFor(id);
        String recentRoomKey = CHAT_ROOM_ACTIVE_BY_MEMBER_INDEX.keyFor(memberId);

        List<String> keys = List.of(lastReadKey, recentRoomKey);
        List<String> args = List.of(id, memberId);

        if (!masterHashRedisTemplate.execute(invalidateChatRoomActivity_lua, keys, args.toArray())) {
            throw new ChatCacheException("[redis] chatroom invalidateActivity() failed!");
        }
    }

    @Override
    public void invalidateRoomInfo(String id) {
        String infoKey = CHAT_ROOM_INFO.keyFor(id);
        List<String> keys = List.of(infoKey);
        List<String> args = List.of(id);

        if (!masterHashRedisTemplate.execute(invalidateChatRoom_lua, keys, args.toArray())) {
            throw new ChatCacheException("[redis] chatroom invalidateInfo() failed!");
        }
    }

    @Override
    public void invalidateRoom(String id, Set<ChatRoomCategory> removeFromCategories) {
        List<String> keys = new ArrayList<>();
        keys.add(CHAT_ROOM_INFO.keyFor(id));
        removeFromCategories.stream()
                .map(category -> CHAT_ROOM_POPULAR_BY_CATEGORY_INDEX.keyFor(category.name()))
                .forEach(keys::add);

        if (!masterHashRedisTemplate.execute(invalidateChatRoom_lua, keys, id)) {
            throw new ChatCacheException("[redis] chatroom invalidate() failed!");
        }
    }

    @Override
    public boolean addToPopularIndex(String id, ChatRoomCategory category, double popularity) {
        List<String> keys = List.of(CHAT_ROOM_POPULAR_BY_CATEGORY_INDEX.keyFor(category.name()));

        Long result = masterHashRedisTemplate.execute(addPopularChatRoom_lua, keys, id, String.valueOf(popularity));
        if (result == null || result < 0) {
            throw new ChatCacheException("[redis] chatroom addToPopularIndex() failed!");
        }
        return result == 1;
    }

    private Optional<ChatMessage> findLastMessage(String roomId) {
        String infoKey = CHAT_MESSAGE_INFO.keyFor(roomId);

        try {
            return registry.getMasterZSet(infoKey)
                    .reverseRange(0, 0)
                    .stream()
                    .findFirst()
                    .map(redisChatMessageCodec::read);
        } catch (RedisConnectionFailureException | RedisSystemException | QueryTimeoutException e) {
            log.warn("[cache] latest message lookup failed. roomId={}", roomId, e);
            return Optional.empty();
        }
    }

    private ChatRoomCacheLookupResult lookupByOrderedIds(List<String> orderedIds) {
        List<ChatRoom> hits = new ArrayList<>();
        List<String> misses = new ArrayList<>();

        for (String roomId : orderedIds) {
            try {
                findById(roomId).ifPresentOrElse(hits::add, () -> misses.add(roomId));
            } catch (RedisConnectionFailureException | RedisSystemException | QueryTimeoutException e) {
                log.warn("[cache] room lookup failed. roomId={}", roomId, e);
                misses.add(roomId);
            }
        }

        return new ChatRoomCacheLookupResult(
                orderedIds,
                hits,
                misses
        );
    }

    private List<String> toRoomInfoArgs(ChatRoom domain) {
        RedisChatRoom entity = RedisChatRoom.fromDomain(domain);
        Map<String, String> entityMap = redisChatRoomCodec.write(entity);

        List<String> args = new ArrayList<>(entityMap.size() * 2);
        entityMap.forEach((k, v) -> {
            args.add(k);
            args.add(v == null ? "" : v);
        });
        return args;
    }
}
