package org.example.chat.chatroom.adapter.out.persistence;

import org.bson.types.ObjectId;
import org.example.chat.chatroom.domain.model.ChatRoomCategory;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.time.Instant;

/** 캐시 repair 가 부르는 조회(FromPrimary·listByIds·listPopular*)는 {@code chat.cache-repair.query-timeout} 으로 끊는다. */
public interface MongoChatRoomRepositoryCustom {

    Optional<MongoChatRoom> findByIdAndDeletedFalseFromPrimary(ObjectId id);

    Optional<MongoChatRoom> findByIdAndDeletedFalseFromSecondary(ObjectId id);

    List<MongoChatRoom> listByIdsAndDeletedFalse(List<ObjectId> ids);

    List<MongoChatRoom> listPopularRooms(
            ChatRoomCategory category,
            int offset,
            int limit
    );

    List<MongoChatRoom> listPopularRoomsAfter(
            ChatRoomCategory category,
            String lastRoomId,
            long lastPopularity,
            int limit)
    ;

    List<MongoChatRoom> listAllByCategory(ChatRoomCategory category);

    void bulkUpdatePopularity(Map<String, Long> roomIdToPopularity);

    Optional<MongoChatRoom> updateRoomAndReturn(ObjectId roomId, Map<String, Object> updates);

    Optional<MongoChatRoom> updateMessageState(ObjectId roomId, int count, Instant lastMessageCreatedAt);

    void incrementRoomField(ObjectId roomId, String field, Integer delta);

    boolean addMemberToOpenRoom(ObjectId roomId, String userId);

    Optional<MongoChatRoom> removeMemberAndCloseIfEmpty(ObjectId roomId, String userId);

    boolean close(ObjectId roomId);

    List<ObjectId> findIdsPendingCleanup(int limit);

    void clearCleanupPending(ObjectId roomId);
}
