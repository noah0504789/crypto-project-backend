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
        persistence.activateMembership(event.getId(), event.getMemberId(), event.getLastMsgSeq());
    }

    public void handle(ChatRoomCacheSaveDlqEvent event) {
        String id = event.getId();
        persistence.findByIdWithLatestMessage(id).ifPresent(cache::warmUp);
    }

    public void handle(ChatRoomCacheUpdateDlqEvent event) {
        String id = event.getId();
        String oldTitle = event.getOldTitle();
        persistence.findByIdWithLatestMessage(id).ifPresent(chatRoom -> cache.recoverRoomUpdate(chatRoom, oldTitle));
    }

    public void handle(ChatRoomCacheDeleteDlqEvent event) {
        cache.deleteRoom(event.getId(), event.getCategory(), event.getTitle(), event.getMemberIds());
    }

    public void handle(ChatRoomCacheActivityInvalidateDlqEvent event) {
        cache.invalidateMembershipActivity(event.getId(), event.getMemberId());
    }

    public void handle(ChatRoomCacheInfoInvalidateDlqEvent event) {
        cache.invalidateRoomInfo(event.getId());
    }
}
