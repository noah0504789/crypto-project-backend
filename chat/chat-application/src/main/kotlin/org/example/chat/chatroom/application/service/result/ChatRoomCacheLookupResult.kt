package org.example.chat.chatroom.application.service.result

import org.example.chat.chatroom.domain.model.ChatRoom

@JvmRecord
data class ChatRoomCacheLookupResult(
    val orderedIds: List<String>,
    val hits: List<ChatRoom>,
    val misses: List<String>,
) {

    fun hasNoIndex(): Boolean = orderedIds.isEmpty()

    fun isAllHit(): Boolean = orderedIds.isNotEmpty() && misses.isEmpty()

    /** 빠졌던 방을 채워 원래 순서대로 돌려준다. 같은 방이면 캐시에 있던 값을 쓴다. */
    fun mergeWith(repaired: List<ChatRoom>, limit: Int): List<ChatRoom> {
        val roomsById = (repaired + hits).associateBy { it.id }

        return orderedIds.mapNotNull { roomsById[it] }.take(limit)
    }
}
