package org.example.chat.chatroom.application.port.out;

import org.example.chat.chatroom.application.service.result.ChatRoomLeaveResult;
import org.example.chat.chatroom.application.service.result.ChatRoomMemberReadState;
import org.example.chat.chatroom.application.service.result.MyChatRoomState;
import org.example.chat.chatroom.domain.model.ChatRoom;
import org.example.chat.chatroom.domain.model.ChatRoomCategory;

import java.util.List;
import java.util.Map;
import java.util.Optional;

public interface ChatRoomPersistencePort {

    Optional<ChatRoom> findById(String id);

    Optional<ChatRoom> findByIdWithLatestMessage(String id);

    List<ChatRoom> listByIdsWithLatestMessage(List<String> ids);

    List<ChatRoom> listPopularRooms(ChatRoomCategory category, int limit);

    List<ChatRoom> listPopularRoomsAfter(
            ChatRoomCategory category,
            String lastRoomId,
            Long lastPopularity,
            int limit
    );

    List<ChatRoom> listRoomsForPopularityRecompute(ChatRoomCategory category);

    void updatePopularities(Map<String, Long> roomIdToPopularity);

    /**
     * 내 방 목록 projection 을 다시 만들 때 쓰는 durable source. 사용자의 membership 전체와 방을
     * 함께 읽어 오며 정렬은 하지 않는다 — 정렬 점수 계산과 복구 상한 적용은 application 이
     * 담당한다(→ {@code MyChatRoomScoreCalculator}).
     */
    List<MyChatRoomState> listMyRoomStates(String memberId);

    Long getLastReadSeq(String id, String memberId);

    List<ChatRoomMemberReadState> listMemberReadStates(String id);

    boolean existsByTitle(String title);


    /** 방과 방장 멤버십 초기 상태를 저장한다. 방장 읽음 위치는 더 큰 값을 되돌리지 않는다. 두 쓰기를 한 트랜잭션으로 묶는 것은 호출자 몫이다. */
    ChatRoom create(ChatRoom chatRoom);

    ChatRoom updateRoomAndReturn(String id, Map<String, Object> updates);

    long updateMessageState(String id, int count, long lastMessageCreatedAtMs);

    void decrementMessageCount(String id);

    void activateMembership(String id, String memberId, Long lastMsgReadSeq);

    /** 열린 방에만 참여시킨다. 방이 없거나 이미 닫혔으면 false. */
    boolean joinMembership(String id, String memberId);

    /** 요청자의 멤버십(읽음 위치)만 지운다. */
    void deleteMembership(String id, String memberId);

    /**
     * 열려 있고 요청자가 참여 중인 방에서 요청자를 빼고, 남은 참여자가 없으면 같은 원자 연산에서 방을 닫는다.
     * 조건에 맞는 방이 없으면(중복 퇴장·이미 닫힘·없는 방) empty.
     */
    Optional<ChatRoomLeaveResult> leave(String id, String memberId);

    /** 열린 방을 닫는다(deleted=true, cleanupPending=true). 이미 닫혔으면 false. 메시지·멤버십 정리는 스케줄러가 한다. */
    boolean close(String id);

    /** 닫혔지만 메시지·멤버십 정리가 남은 방(cleanupPending=true) ID 를 오래된 순으로 돌려준다. */
    List<String> findRoomIdsPendingCleanup(int limit);

    /** 닫힌 방의 메시지를 soft delete 하고 멤버십을 지운 뒤 cleanupPending 을 해제한다. 여러 번 실행해도 결과가 같다. */
    void cleanupClosedRoom(String id);
}
