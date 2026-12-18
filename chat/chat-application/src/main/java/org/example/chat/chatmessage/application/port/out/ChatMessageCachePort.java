package org.example.chat.chatmessage.application.port.out;

import org.example.chat.chatmessage.domain.model.ChatMessage;

import java.util.List;

public interface ChatMessageCachePort {

    List<ChatMessage> listLatestMessages(String roomId, int limit);

    List<ChatMessage> listMessagesBefore(
            String roomId,
            String lastMsgId,
            Long lastCreatedAtMs,
            int limit
    );

    void save(ChatMessage message);

    void warmUpList(List<ChatMessage> messages, String roomId);

    /** 캐시의 순서·본문·접근 기록에서 이 메시지만 지운다. 같은 방의 다른 메시지는 그대로 둔다. */
    void hardDelete(
            String id,
            String roomId,
            long fallbackMsgCreatedAtMs
    );
}
