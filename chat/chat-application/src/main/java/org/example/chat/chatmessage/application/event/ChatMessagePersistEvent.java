package org.example.chat.chatmessage.application.event;

import org.example.chat.chatmessage.application.port.in.ChatMessageEventHandler;
import org.example.common.enums.KafkaMessageType;
import org.example.common.event.HandleableEvent;
import org.example.contract.chatmessage.ChatMessagePayload;

/**
 * 방 멤버 목록은 방 단위 projector에서 관리한다.
 */
public record ChatMessagePersistEvent(ChatMessagePayload payload) implements HandleableEvent<ChatMessageEventHandler> {

    @Override
    public void handle(ChatMessageEventHandler handler, String txId) {
        handler.handle(this, txId);
    }
}
