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

    /**
     * 캐시에서 메시지를 지운다. createdAtMs 를 알면(저장된 메시지 취소) 그 점수 자리만 찾아 지우고, 모르면 최신 구간에서 찾는다.
     * 캐시에 있는데 찾지 못하면(범위 밖) 그 방의 메시지 캐시를 무효화해 MongoDB 기준으로 다시 채우게 한다.
     */
    void hardDelete(
            String id,
            String roomId,
            long fallbackMsgCreatedAtMs,
            Long createdAtMs
    );
}
