package org.example.chat.chatmessage.adapter.out.persistence;

import org.bson.types.ObjectId;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** 캐시 repair 가 부르는 조회(FromPrimary·listLatest*·listMessagesBefore)는 {@code chat.cache-repair.query-timeout} 으로 끊는다. */
public interface MongoChatMessageRepositoryCustom {

    Optional<MongoChatMessage> findLatestByRoomIdFromPrimary(ObjectId roomId);

    List<MongoChatMessage> listLatestMessages(ObjectId roomId, int limit);

    Optional<MongoChatMessage> findLatestMessageExcluding(String roomId, String excludedMsgId);

    Optional<MongoChatMessage> findLatestByRoomIdFromSecondary(ObjectId roomId);

    List<MongoChatMessage> listMessagesBefore(
            ObjectId roomId,
            ObjectId lastMsgId,
            Instant lastCreatedAt,
            int limit
    );

    List<MongoChatMessage> listLatestMessagesByRoomIds(List<ObjectId> roomIds);

    List<MongoChatMessage> listLatestMessagesByRoomIdsFromSecondary(List<ObjectId> roomIds);

    /** 같은 _id 의 문서(삭제 표식 포함)가 없는 것만 넣고, 실제로 넣은 _id 를 돌려준다. */
    Set<ObjectId> insertIfAbsent(List<MongoChatMessage> messages);

    void softDeleteByRoomId(ObjectId roomId);

    /** _id·방이 맞는 문서를 삭제 표식으로 바꾸거나 새로 만든다. 바뀌기 전 문서를 돌려준다(새로 만들었으면 empty). */
    Optional<MongoChatMessage> markDeleted(ObjectId id, ObjectId roomId, Instant now);
}
