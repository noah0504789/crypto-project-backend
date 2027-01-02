package org.example.chat.chatmessage.adapter.out.cache

import com.fasterxml.jackson.annotation.JsonProperty
import java.time.Instant

data class RedisChatMessage(
    val id: String?,
    @field:JsonProperty("room_id") val roomId: String?,
    @field:JsonProperty("writer_id") val writerId: String?,
    val content: String?,
    @field:JsonProperty("created_at") val createdAt: Instant?,
)
