package org.example.chat.chatroom.application.port.out;

import org.example.chat.chatroom.application.service.result.ChatRoomCacheLookupResult;
import org.example.chat.chatroom.domain.model.ChatRoom;
import org.example.chat.chatroom.domain.model.ChatRoomCategory;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;

public interface ChatRoomCachePort {

    void warmUp(ChatRoom room);

    void warmUpList(List<ChatRoom> rooms);

    void rebuildPopularIndex(ChatRoomCategory category, List<ChatRoom> rooms);

    /**
     * 한 사용자의 내 방 정렬 인덱스를 통째 다시 만든다. Redis projection 이 비었을 때
     * Mongo(방 watermark + 읽음 위치)로 계산한 결과를 심는 경로다.
     */
    void rebuildActiveIndex(String memberId, Map<String, Long> roomIdToScore);

    OptionalLong leaveMembership(String id, String memberId);

    void deleteRoom(
            String id,
            ChatRoomCategory category,
            String title,
            Set<String> memberIds
    );

    Optional<Long> getLastReadSeq(String roomId, String memberId);

    Optional<ChatRoom> findById(String id);

    ChatRoomCacheLookupResult listPopularRooms(ChatRoomCategory category, int limit);

    ChatRoomCacheLookupResult listPopularRoomsAfter(
            ChatRoomCategory category,
            String lastRoomId,
            Long lastPopularity,
            int limit
    );

    ChatRoomCacheLookupResult listLatestActiveRooms(String memberId, int limit);

    ChatRoomCacheLookupResult listActiveRoomsBefore(
            String memberId,
            String lastRoomId,
            Long score,
            int limit
    );

    void updateLastReadSeq(
            String id,
            String memberId,
            Long lastReadSeq
    );

    void updateActivityScore(
            String id,
            String memberId,
            Long score
    );

    void invalidateMembershipActivity(String id, String memberId);

    void invalidateRoomInfo(String id);

    /** 방 정보를 지우고(다음 조회가 MongoDB 로 다시 채운다) removeFromCategories 의 인기방 목록에서 방을 뺀다. */
    void invalidateRoom(String id, Set<ChatRoomCategory> removeFromCategories);

    /**
     * 인기방 목록이 있으면 방을 넣고 true. 목록이 없으면 넣지 않고 false — 없는 목록에 방 하나만 넣으면 빠진 방이 있는 목록이 되므로,
     * 호출자는 {@code PopularChatRoomRefreshUseCase.rebuildIndex} 로 목록을 통째로 만든다.
     */
    boolean addToPopularIndex(String id, ChatRoomCategory category, double popularity);
}
