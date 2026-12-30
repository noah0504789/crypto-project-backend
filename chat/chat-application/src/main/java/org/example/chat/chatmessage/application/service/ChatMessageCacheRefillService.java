package org.example.chat.chatmessage.application.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.chat.chatmessage.application.event.ChatMessageCacheRefillEvent;
import org.example.chat.chatmessage.application.event.dlq.ChatMessageCacheRefillDlqEvent;
import org.example.chat.chatmessage.application.event.dlq.ChatMessageDlqEventList;
import org.example.chat.chatmessage.application.mapper.ChatMessagePayloadMapper;
import org.example.chat.chatmessage.application.port.in.ChatMessageCacheRefillHandler;
import org.example.chat.chatmessage.application.port.out.ChatMessageCachePort;
import org.example.chat.chatmessage.application.port.out.ChatMessagePersistencePort;
import org.example.chat.chatmessage.application.service.result.ChatMessageStoredState;
import org.example.chat.chatroom.application.port.out.ChatRoomPersistencePort;
import org.example.chat.exception.TemporaryChatCacheException;
import org.example.chat.exception.TemporaryChatPersistenceException;
import org.example.common.dlq.application.port.out.DlqEventListPublishPort;
import org.example.contract.chatmessage.ChatMessagePayload;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class ChatMessageCacheRefillService implements ChatMessageCacheRefillHandler {

    private final ChatMessagePersistencePort chatMessagePersistencePort;
    private final ChatRoomPersistencePort chatRoomPersistencePort;
    private final ChatMessageCachePort chatMessageCachePort;
    private final DlqEventListPublishPort dlqEventListPublishPort;

    @Override
    public void handle(ChatMessageCacheRefillEvent event, String txId) {
        ChatMessagePayload payload = event.getPayload();

        try {
            refill(payload);
        } catch (TemporaryChatCacheException | TemporaryChatPersistenceException e) {
            log.warn("[cache] chat message refill will be retried. messageId={}, roomId={}, txId={}, error={}",
                    payload.id(), payload.roomId(), txId, e.getMessage());
            throw e;
        } catch (RuntimeException e) {
            log.error("[dlq] chat message refill failed. messageId={}, roomId={}, txId={}",
                    payload.id(), payload.roomId(), txId, e);
            dlqEventListPublishPort.publish(ChatMessageDlqEventList.of(new ChatMessageCacheRefillDlqEvent(payload, e.getMessage())));
        }
    }

    public void refill(ChatMessagePayload payload) {
        // Redis 가 죽어 있던 동안의 취소는 캐시에 삭제 표식을 남기지 못했을 수 있어 MongoDB 로 확인한다.
        ChatMessageStoredState state = chatMessagePersistencePort.findStoredState(payload.id());

        if (state == ChatMessageStoredState.DELETED || chatRoomPersistencePort.findById(payload.roomId()).isEmpty()) {
            return;
        }

        chatMessageCachePort.refill(ChatMessagePayloadMapper.toDomain(payload), state == ChatMessageStoredState.STORED);
    }
}
