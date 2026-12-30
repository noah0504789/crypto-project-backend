package org.example.chat.chatmessage.application.port.in;

import org.example.chat.chatmessage.application.event.ChatMessageCacheRefillEvent;

public interface ChatMessageCacheRefillHandler {

    /** 일시 장애는 예외로 올려 소비자가 성공할 때까지 다시 시도하게 하고, 그 밖의 실패는 DLQ 에 남긴다. */
    void handle(ChatMessageCacheRefillEvent event, String txId);
}
