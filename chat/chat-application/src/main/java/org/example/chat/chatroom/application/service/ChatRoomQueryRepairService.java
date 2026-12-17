package org.example.chat.chatroom.application.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.chat.cache.application.exception.ChatCacheRepairUnavailableException;
import org.example.chat.cache.application.port.out.CacheRepairPort;
import org.example.chat.chatroom.application.service.query.ListMyChatRoomsQuery;
import org.example.chat.chatroom.application.service.query.ListPopularChatRoomsQuery;
import org.example.chat.chatroom.application.service.result.ChatRoomCacheLookupResult;
import org.example.chat.chatroom.application.port.out.ChatRoomCachePort;
import org.example.chat.chatroom.application.port.out.ChatRoomPersistencePort;
import org.example.chat.chatroom.application.properties.MyChatRoomProperties;
import org.example.chat.chatroom.application.properties.PopularChatRoomProperties;
import org.example.chat.chatroom.application.port.in.PopularChatRoomRefreshUseCase;
import org.example.chat.chatroom.application.service.result.MyChatRoomState;
import org.example.chat.chatroom.domain.service.MyChatRoomScoreCalculator;
import org.example.chat.chatroom.domain.model.ChatRoom;
import org.example.chat.chatroom.domain.model.ChatRoomCategory;
import org.example.chat.chatroom.application.exception.ChatRoomNotFoundException;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Slf4j
@Service
@RequiredArgsConstructor
public class ChatRoomQueryRepairService {

    private final ChatRoomCachePort cache;
    private final ChatRoomPersistencePort persistence;
    private final MyChatRoomProperties myChatRoomProperties;
    private final CacheRepairPort cacheRepair;
    private final PopularChatRoomRefreshUseCase popularChatRoomRefresh;
    private final PopularChatRoomProperties popularChatRoomProperties;

    public ChatRoom repairRoom(String roomId) {
        return cacheRepair.repair(
                "chatroom:findById:" + roomId,
                () -> cache.findById(roomId)
                        .orElseGet(() -> loadRoomAndWarmUp(roomId))
        );
    }

    public List<ChatRoom> repairRoomsByIds(List<String> roomIds) {
        if (roomIds == null || roomIds.isEmpty()) {
            return List.of();
        }

        return roomIds.stream()
                .map(this::repairRoomSafely)
                .filter(Objects::nonNull)
                .toList();
    }

    public List<ChatRoom> repairPopularRooms(ChatRoomCategory category, int limit) {
        return cacheRepair.repair(
                "chatroom:listMostPopular:" + category.name() + ":" + limit,
                () -> repairCachedRooms(
                        cache.listPopularRooms(category, limit),
                        () -> loadPopularRoomsAndWarmUp(category, limit),
                        limit
                )
        );
    }

    public List<ChatRoom> repairPopularRoomsAfter(ListPopularChatRoomsQuery query) {
        return cacheRepair.repair(
                "chatroom:listNextPopular:" + query.category().name() + ":" + query.lastRoomId() + ":" + query.lastPopularity() + ":" + query.limit(),
                () -> repairCachedRooms(
                        cache.listPopularRoomsAfter(query.category(), query.lastRoomId(), query.lastPopularity(), query.limit()),
                        () -> loadPopularRoomsAfterAndWarmUp(query.category(), query.lastRoomId(), query.lastPopularity(), query.limit()),
                        query.limit()
                )
        );
    }

    public List<ChatRoom> repairMyRooms(String memberId, int limit) {
        return cacheRepair.repair(
                "chatroom:listLatestActive:" + memberId + ":" + limit,
                () -> repairCachedRooms(
                        cache.listLatestActiveRooms(memberId, limit),
                        () -> rebuildMyRoomIndexAndPage(memberId, null, null, limit),
                        limit
                )
        );
    }

    public List<ChatRoom> repairMyRoomsBefore(ListMyChatRoomsQuery query, Long score) {
        return cacheRepair.repair(
                "chatroom:listActiveBefore:" + query.memberId() + ":" + query.lastMsgId() + ":" + score + ":" + query.limit(),
                () -> repairCachedRooms(
                        cache.listActiveRoomsBefore(query.memberId(), query.lastMsgId(), score, query.limit()),
                        () -> rebuildMyRoomIndexAndPage(query.memberId(), query.lastMsgId(), score, query.limit()),
                        query.limit()
                )
        );
    }

    private List<ChatRoom> repairCachedRooms(
            ChatRoomCacheLookupResult cached,
            Supplier<List<ChatRoom>> noIndexLoader,
            int limit
    ) {
        if (cached.hasNoIndex()) {
            return noIndexLoader.get();
        }

        if (cached.isAllHit()) {
            return cached.hits();
        }

        List<ChatRoom> repaired = loadRoomsAndWarmUp(cached.misses());

        return mergeRoomsByOriginalOrder(
                cached.orderedIds(),
                cached.hits(),
                repaired,
                limit
        );
    }

    private ChatRoom loadRoomAndWarmUp(String roomId) {
        ChatRoom stored = persistence.findByIdWithLatestMessage(roomId)
                .orElseThrow(() -> new ChatRoomNotFoundException(roomId));

        warmUpSafely(stored);

        return stored;
    }

    /** 바깥 목록 repair 가 이미 락을 쥐고 있으므로 빠진 방마다 2단 repair 를 다시 타지 않고 한 번에 읽는다. */
    private List<ChatRoom> loadRoomsAndWarmUp(List<String> roomIds) {
        return warmUpAndReturn(persistence.listByIdsWithLatestMessage(roomIds));
    }

    // 목록이 없으면 이번 페이지만 채우지 않고 상위 N개로 목록을 통째로 만든다. 그러지 않으면 다음 재계산까지 매번 MongoDB 로 간다.
    private List<ChatRoom> loadPopularRoomsAndWarmUp(ChatRoomCategory category, int limit) {
        if (limit > popularChatRoomProperties.indexSize()) {
            return warmUpAndReturn(persistence.listPopularRooms(category, limit));
        }

        List<ChatRoom> topRooms = popularChatRoomRefresh.rebuildIndex(category);
        return warmUpAndReturn(topRooms.subList(0, Math.min(limit, topRooms.size())));
    }

    private List<ChatRoom> loadPopularRoomsAfterAndWarmUp(
            ChatRoomCategory category,
            String lastId,
            Long lastPopularity,
            int limit
    ) {
        return warmUpAndReturn(
                persistence.listPopularRoomsAfter(category, lastId, lastPopularity, limit)
        );
    }

    /**
     * 내 방 정렬 인덱스가 통째로 비었을 때 Mongo(durable source)로 다시 만든다.
     *
     * <p>정렬 키 {@code (unread, lastMsgCreatedAt, roomId)} 는 방 쪽 사실과 사용자 읽음 위치가
     * 섞여 있어 Mongo 인덱스 하나로는 정렬할 수 없다. 그래서 사용자의 membership 전체와 방을
     * batch로 읽어 여기서 계산·정렬하고, 상위 {@code chat.my-room.rebuild-limit}개를 Redis
     * 인덱스에 통째로 심은 뒤 요청한 페이지만 잘라 돌려준다.
     */
    private List<ChatRoom> rebuildMyRoomIndexAndPage(
            String memberId,
            String cursorRoomId,
            Long cursorScore,
            int limit
    ) {
        List<ScoredChatRoom> scoredRooms = scoreMyRooms(memberId);

        if (scoredRooms.isEmpty()) {
            return List.of();
        }

        warmUpListSafely(scoredRooms.stream().map(ScoredChatRoom::room).toList());
        rebuildActiveIndexSafely(memberId, scoredRooms);

        return scoredRooms.stream()
                .filter(scored -> scored.isBefore(cursorScore, cursorRoomId))
                .limit(limit)
                .map(ScoredChatRoom::room)
                .toList();
    }

    private List<ScoredChatRoom> scoreMyRooms(String memberId) {
        return persistence.listMyRoomStates(memberId)
                .stream()
                .map(ScoredChatRoom::from)
                .sorted(
                        Comparator.comparingLong(ScoredChatRoom::score).reversed()
                                .thenComparing(Comparator.comparing((ScoredChatRoom scored) -> scored.room().getId()).reversed())
                )
                .limit(myChatRoomProperties.rebuildLimit())
                .toList();
    }

    private void rebuildActiveIndexSafely(String memberId, List<ScoredChatRoom> scoredRooms) {
        try {
            Map<String, Long> roomIdToScore = new LinkedHashMap<>();
            scoredRooms.forEach(scored -> roomIdToScore.put(scored.room().getId(), scored.score()));

            cache.rebuildActiveIndex(memberId, roomIdToScore);
        } catch (RuntimeException e) {
            log.warn("[projection] my chatroom index rebuild failed. memberId={}, size={}", memberId, scoredRooms.size(), e);
        }
    }

    private List<ChatRoom> warmUpAndReturn(List<ChatRoom> rooms) {
        if (rooms.isEmpty()) {
            return List.of();
        }

        warmUpListSafely(rooms);

        return rooms;
    }

    /** 방 하나를 못 채우면 목록에서 빼되, 일시 장애는 일부가 빠진 목록을 성공으로 내보내지 않도록 위로 올린다. */
    private ChatRoom repairRoomSafely(String roomId) {
        try {
            return repairRoom(roomId);
        } catch (ChatCacheRepairUnavailableException e) {
            throw e;
        } catch (RuntimeException e) {
            log.warn(
                    "[chatroom cache partial repair skipped] roomId={}, reason={}",
                    roomId,
                    e.getMessage()
            );
            return null;
        }
    }

    private void warmUpSafely(ChatRoom room) {
        try {
            cache.warmUp(room);
        } catch (RuntimeException e) {
            log.warn("[cache] chatroom warmUp failed. roomId={}", room.getId(), e);
        }
    }

    private void warmUpListSafely(List<ChatRoom> rooms) {
        if (rooms.isEmpty()) {
            return;
        }

        try {
            cache.warmUpList(rooms);
        } catch (RuntimeException e) {
            log.warn("[cache] chatroom warmUpList failed. size={}", rooms.size(), e);
        }
    }

    private List<ChatRoom> mergeRoomsByOriginalOrder(
            List<String> orderedIds,
            List<ChatRoom> hits,
            List<ChatRoom> repaired,
            int limit
    ) {
        Map<String, ChatRoom> chatRoomMap = Stream.concat(hits.stream(), repaired.stream())
                .collect(Collectors.toMap(
                        ChatRoom::getId,
                        Function.identity(),
                        (left, right) -> left
                ));

        return orderedIds.stream()
                .map(chatRoomMap::get)
                .filter(Objects::nonNull)
                .limit(limit)
                .toList();
    }

    /**
     * 방과 그 사용자의 정렬 점수. 점수 규칙은 {@link MyChatRoomScoreCalculator} 한 곳에서만 온다.
     */
    private record ScoredChatRoom(ChatRoom room, long score) {

        private static ScoredChatRoom from(MyChatRoomState state) {
            ChatRoom room = state.room();
            long lastMsgCreatedAtMs = room.lastMsgCreatedAtMs();

            long score = room.hasUnread(state.lastMsgReadSeq())
                    ? MyChatRoomScoreCalculator.unread(lastMsgCreatedAtMs)
                    : MyChatRoomScoreCalculator.read(lastMsgCreatedAtMs);

            return new ScoredChatRoom(room, score);
        }

        private boolean isBefore(Long cursorScore, String cursorRoomId) {
            if (cursorScore == null) {
                return true;
            }

            if (score != cursorScore) {
                return score < cursorScore;
            }

            return cursorRoomId != null && room.getId().compareTo(cursorRoomId) < 0;
        }
    }
}
