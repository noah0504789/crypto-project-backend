package org.example.chat.chatroom.application.service;

import lombok.RequiredArgsConstructor;
import org.example.chat.chatroom.application.event.dlq.*;
import org.example.chat.chatroom.application.port.out.ChatRoomCachePort;
import org.example.chat.chatroom.application.port.out.ChatRoomPersistencePort;
import org.example.chat.chatroom.application.port.in.ChatRoomDlqHandler;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ChatRoomDlqService implements ChatRoomDlqHandler {

    private final ChatRoomPersistencePort persistence;
    private final ChatRoomCachePort cache;

    // TODO: DLQ 실패 정책 (로그 + 알림)

    public void handle(ChatRoomActiveDlqEvent event) {
        if (persistence.findById(event.getId()).isEmpty()) {
            return;
        }
        persistence.activateMembership(event.getId(), event.getMemberId(), event.getLastMsgSeq());
    }

    public void handle(ChatRoomCacheDeleteDlqEvent event) {
        cache.deleteRoom(event.getId(), event.getCategory(), event.getTitle(), event.getMemberIds());
    }

    public void handle(ChatRoomMemberActivityCacheInvalidateDlqEvent event) {
        cache.invalidateMembershipActivity(event.getId(), event.getMemberId());
    }

    public void handle(ChatRoomInfoCacheInvalidateDlqEvent event) {
        cache.invalidateRoom(event.getId(), event.getCategories());
    }
}
