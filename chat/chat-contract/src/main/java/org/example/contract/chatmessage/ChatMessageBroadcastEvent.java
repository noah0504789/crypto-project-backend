package org.example.contract.chatmessage;

public record ChatMessageBroadcastEvent(ChatMessagePayload payload, String clientMessageId) {
}
