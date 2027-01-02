package org.example.chat.chatmessage.application.port.out

import org.example.chat.chatmessage.application.service.result.ChatMessageDeleteOutcome
import org.example.chat.chatmessage.application.service.result.ChatMessageStoredState
import org.example.chat.chatmessage.domain.model.ChatMessage
import java.util.Optional

interface ChatMessagePersistencePort {

    /** 같은 ID 의 문서(삭제 표식 포함)가 없을 때만 넣는다. 이미 있으면 DuplicateChatMessageException. */
    fun save(chatMessage: ChatMessage): ChatMessage

    /** 같은 ID 의 문서(삭제 표식 포함)가 없는 메시지만 넣고, 실제로 넣은 ID 를 돌려준다. */
    fun saveAll(chatMessages: Set<ChatMessage>): Set<String>

    /** 본문을 지우고 같은 ID 로 삭제 표식(deleted=true)을 남긴다. 본문이 없어도 표식을 만든다. 다른 방의 메시지면 거절한다. */
    fun markDeleted(id: String, roomId: String): ChatMessageDeleteOutcome

    fun findStoredState(id: String): ChatMessageStoredState

    fun findLatestMessageExcluding(roomId: String, id: String): Optional<ChatMessage>

    fun listLatestMessages(roomId: String, limit: Int): List<ChatMessage>

    fun listMessagesBefore(roomId: String, lastMsgId: String, lastCreatedAtMs: Long, limit: Int): List<ChatMessage>
}
