package org.example.websocket.gateway.adapter.`in`.websocket.stomp.dto

import org.example.common.validation.ValidationResult

@JvmRecord
data class StompChatMessageAckResponse(
    val id: String?,
    val clientMessageId: String?,
    val success: Boolean,
    val ts: Long,
    val errors: ValidationResult?,
    val errorCode: String?,
) {

    companion object {
        fun ofFailure(clientMessageId: String?, errorCode: String): StompChatMessageAckResponse =
            StompChatMessageAckResponse(null, clientMessageId, false, 0L, null, errorCode)
    }
}
