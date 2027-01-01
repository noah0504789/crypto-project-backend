package org.example.websocket.gateway.chatmessage.adapter.out.stomp.payload

import org.example.common.validation.ValidationResult

data class StompChatMessageAckPayload(
    val id: String?,
    val clientMessageId: String,
    val success: Boolean,
    val ts: Long,
    val errors: ValidationResult?,
    val errorCode: String?,
) {

    companion object {
        fun ofSuccess(id: String, clientMessageId: String, success: Boolean, ts: Long): StompChatMessageAckPayload =
            StompChatMessageAckPayload(id, clientMessageId, success, ts, null, null)

        fun ofFailure(clientMessageId: String, errorCode: String): StompChatMessageAckPayload =
            StompChatMessageAckPayload(null, clientMessageId, false, 0L, null, errorCode)
    }
}
