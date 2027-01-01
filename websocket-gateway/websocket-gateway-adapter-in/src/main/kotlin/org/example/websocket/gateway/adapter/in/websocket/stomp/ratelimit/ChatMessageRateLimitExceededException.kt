package org.example.websocket.gateway.adapter.`in`.websocket.stomp.ratelimit

class ChatMessageRateLimitExceededException(val clientMessageId: String?) :
    RuntimeException("Chat message rate limit exceeded")
