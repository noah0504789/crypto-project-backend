package org.example.websocket.gateway.chatmessage.adapter.out.stomp.payload

/** 프론트와의 wire 계약. `messages` 순서가 서버가 받은 순서다. */
data class StompChatMessageBatchPayload(
    val roomId: String,
    val messages: List<StompChatMessagePayload>,
)
