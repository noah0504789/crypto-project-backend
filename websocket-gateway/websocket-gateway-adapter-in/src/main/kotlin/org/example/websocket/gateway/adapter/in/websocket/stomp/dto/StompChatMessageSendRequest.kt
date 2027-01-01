package org.example.websocket.gateway.adapter.`in`.websocket.stomp.dto

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

@JvmRecord
data class StompChatMessageSendRequest(
    @field:NotBlank
    val clientMessageId: String?,

    @field:NotBlank
    val roomId: String?,

    @field:NotBlank
    val writerId: String?,

    @field:NotBlank
    @field:Size(max = 1000)
    val content: String?,
)
