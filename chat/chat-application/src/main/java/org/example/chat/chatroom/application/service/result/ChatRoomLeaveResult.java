package org.example.chat.chatroom.application.service.result;

import org.example.chat.chatroom.domain.model.ChatRoomCategory;

import java.util.Set;

/**
 * 퇴장 원자 연산의 결과. closed 면 이 퇴장으로 마지막 참여자가 나가 방이 닫혔고(deleted=true, cleanupPending=true),
 * memberIdsBeforeLeave 는 방 전체 캐시를 지울 때 쓴다.
 */
public record ChatRoomLeaveResult(
        boolean closed,
        ChatRoomCategory category,
        String title,
        Set<String> memberIdsBeforeLeave
) {

    public ChatRoomLeaveResult {
        memberIdsBeforeLeave = memberIdsBeforeLeave == null ? Set.of() : Set.copyOf(memberIdsBeforeLeave);
    }
}
