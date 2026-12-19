package org.example.websocket.gateway.chatmessage.application.service.command;

public record ChatMessageSaveCommand(
        String clientMessageId,
        String messageId,
        String roomId,
        String writerId,
        String content
) {

    public static ChatMessageSaveCommand of(ChatMessageSendCommand command, String messageId) {
        return new ChatMessageSaveCommand(
                command.clientMessageId(),
                messageId,
                command.roomId(),
                command.writerId(),
                command.content()
        );
    }
}
