package org.example.websocket.gateway.chatmessage.application.exception;

import lombok.Getter;

@Getter
public class ChatMessageCommandException extends RuntimeException {

    private final ChatMessageCommandFailureCode code;

    public ChatMessageCommandException(ChatMessageCommandFailureCode code, Throwable cause) {
        super(code.name(), cause);
        this.code = code;
    }

    public static ChatMessageCommandFailureCode resolveCode(Throwable error) {
        Throwable cur = error;

        while (cur != null) {
            if (cur instanceof ChatMessageCommandException e) {
                return e.getCode();
            }

            cur = cur.getCause();
        }

        return ChatMessageCommandFailureCode.UNKNOWN;
    }
}
