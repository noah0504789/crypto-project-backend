package org.example.chat.chatmessage.domain.model

import org.example.common.time.ServiceTimeConverter
import java.time.Instant
import java.time.LocalDateTime

class ChatMessage private constructor(
    val id: String,
    val roomId: String,
    val writerId: String,
    val content: String,
    val createdAt: LocalDateTime,
) {

    // 캐시에 저장된 JSON 을 Jackson 이 읽을 때만 쓴다. 값은 그 뒤에 채워진다.
    @Suppress("unused")
    private constructor() : this("", "", "", "", LocalDateTime.MIN)

    fun createdAtInstant(): Instant = ServiceTimeConverter.toInstant(createdAt)

    fun createdAtEpochMillis(): Long = createdAtInstant().toEpochMilli()

    override fun equals(other: Any?): Boolean = this === other || (other is ChatMessage && id == other.id)

    companion object {

        @JvmStatic
        fun create(
            id: String,
            roomId: String,
            writerId: String,
            content: String,
            createdAt: LocalDateTime,
        ): ChatMessage = ChatMessage(id, roomId, writerId, content, createdAt)

        @JvmStatic
        fun rehydrate(
            id: String,
            roomId: String,
            writerId: String,
            content: String,
            createdAt: Instant,
        ): ChatMessage = ChatMessage(id, roomId, writerId, content, ServiceTimeConverter.toLocalDateTime(createdAt))
    }
}
