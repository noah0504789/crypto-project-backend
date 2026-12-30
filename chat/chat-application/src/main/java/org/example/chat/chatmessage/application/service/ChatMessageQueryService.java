package org.example.chat.chatmessage.application.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.chat.chatmessage.application.port.in.ChatMessageQueryUseCase;
import org.example.chat.chatmessage.application.port.out.ChatMessageCachePort;
import org.example.chat.chatmessage.application.service.query.ListChatMessagesQuery;
import org.example.chat.chatmessage.domain.model.ChatMessage;
import org.example.chat.chatroom.application.port.in.ChatRoomQueryUseCase;
import org.example.chat.chatroom.domain.model.ChatRoom;
import org.springframework.stereotype.Service;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class ChatMessageQueryService implements ChatMessageQueryUseCase {

    private final ChatMessageCachePort cache;
    private final ChatMessageQueryRepairService queryRepairService;
    private final ChatRoomQueryUseCase chatRoomQueryUseCase;

    @Override
    public List<ChatMessage> listMessages(ListChatMessagesQuery query) {
        ChatRoom chatRoom = chatRoomQueryUseCase.getRoom(query.roomId());
        chatRoom.validateMember(query.myUserId());

        List<ChatMessage> cached = query.hasNoCursor()
                ? cache.listLatestMessages(query.roomId(), query.limit())
                : cache.listMessagesBefore(query.roomId(), query.lastMsgId(), query.cursorCreatedAtMs(), query.limit());

        // 모자라면 원래 그만큼뿐인지 캐시에서 빠진 것인지 알 수 없어 MongoDB 까지 확인한다.
        if (cached.size() >= query.limit()) {
            return cached;
        }

        return query.hasNoCursor()
                ? queryRepairService.repairLatest(query.roomId(), query.limit())
                : queryRepairService.repairPrev(query);
    }
}
