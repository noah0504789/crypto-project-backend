package org.example.chat.chatmessage.application.port.out;

import org.example.chat.chatmessage.application.service.result.ChatMessageDeleteOutcome;
import org.example.chat.chatmessage.application.service.result.ChatMessageStoredState;
import org.example.chat.chatmessage.domain.model.ChatMessage;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface ChatMessagePersistencePort {

    /** 같은 ID 의 문서(삭제 표식 포함)가 없을 때만 넣는다. 이미 있으면 DuplicateChatMessageException. */
    ChatMessage save(ChatMessage chatMessage);

    /** 같은 ID 의 문서(삭제 표식 포함)가 없는 메시지만 넣고, 실제로 넣은 ID 를 돌려준다. */
    Set<String> saveAll(Set<ChatMessage> chatMessages);

    /** 본문을 지우고 같은 ID 로 삭제 표식(deleted=true)을 남긴다. 본문이 없어도 표식을 만든다. 다른 방의 메시지면 거절한다. */
    ChatMessageDeleteOutcome markDeleted(String id, String roomId);

    ChatMessageStoredState findStoredState(String id);

    Optional<ChatMessage> findLatestMessageExcluding(String roomId, String id);

    List<ChatMessage> listLatestMessages(String roomId, int limit);

    List<ChatMessage> listMessagesBefore(
            String roomId,
            String lastMsgId,
            Long lastCreatedAtMs,
            int limit
    );
}
