package org.example.chat.chatroom.adapter.out.cache

import com.fasterxml.jackson.annotation.JsonProperty
import org.example.chat.chatroom.domain.model.ChatRoom
import org.example.chat.chatroom.domain.model.ChatRoomCategory
import org.example.common.time.ServiceTimeConverter
import java.time.Instant
import java.time.LocalDateTime

// 방 hash 에 일부 값만 있을 수 있어 모든 값이 비어 있을 수 있다.
data class RedisChatRoom(
    val id: String?,
    @field:JsonProperty("host_id") val hostId: String?,
    val title: String?,
    val description: String?,
    val category: ChatRoomCategory?,
    @field:JsonProperty("member_ids") val memberIds: Set<String>?,
    @field:JsonProperty("msg_cnt") val msgCnt: Long?,
    @field:JsonProperty("last_msg_seq") val lastMsgSeq: Long?,
    @field:JsonProperty("created_at") val createdAt: Instant?,
) {

    fun createdAtLocalDateTime(): LocalDateTime? = ServiceTimeConverter.toLocalDateTime(createdAt)

    companion object {

        @JvmStatic
        fun fromDomain(domain: ChatRoom): RedisChatRoom = RedisChatRoom(
            id = domain.id,
            hostId = domain.hostId,
            title = domain.title,
            description = domain.description,
            category = domain.category,
            memberIds = domain.memberIds,
            msgCnt = domain.msgCnt ?: 0L,
            lastMsgSeq = domain.lastMsgSeq,
            createdAt = domain.createdAtInstant(),
        )
    }
}
