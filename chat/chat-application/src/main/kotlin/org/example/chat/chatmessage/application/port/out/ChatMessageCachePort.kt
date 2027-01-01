package org.example.chat.chatmessage.application.port.out

import org.example.chat.chatmessage.domain.model.ChatMessage

interface ChatMessageCachePort {

    fun listLatestMessages(roomId: String, limit: Int): List<ChatMessage>

    fun listMessagesBefore(roomId: String, lastMsgId: String, lastCreatedAtMs: Long, limit: Int): List<ChatMessage>

    fun save(message: ChatMessage)

    /**
     * 캐시 저장이 실패했던 메시지를 다시 넣는다. 이미 있거나 취소됐으면 그대로 둔다.
     * MongoDB 에 저장된 메시지면 방 메시지 수가 두 번 세어질 수 있어 방 정보 캐시를 지워 다시 읽게 한다.
     */
    fun refill(message: ChatMessage, stored: Boolean)

    fun warmUpList(messages: List<ChatMessage>, roomId: String)

    /** 캐시의 순서·본문·접근 기록에서 이 메시지만 지운다. 같은 방의 다른 메시지는 그대로 둔다. */
    fun hardDelete(id: String, roomId: String, fallbackMsgCreatedAtMs: Long)
}
