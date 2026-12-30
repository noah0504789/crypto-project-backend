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

    /**
     * 캐시 저장이 실패했던 메시지를 다시 넣는다. 이미 있거나 취소됐으면 그대로 둔다.
     * MongoDB 에 저장된 메시지면 방 메시지 수가 두 번 세어질 수 있어 방 정보 캐시를 지워 다시 읽게 한다.
     */
    void refill(ChatMessage message, boolean stored);

    void warmUpList(List<ChatMessage> messages, String roomId);

    /** 캐시의 순서·본문·접근 기록에서 이 메시지만 지운다. 같은 방의 다른 메시지는 그대로 둔다. */
    void hardDelete(
            String id,
            String roomId,
            long fallbackMsgCreatedAtMs
    );
}
