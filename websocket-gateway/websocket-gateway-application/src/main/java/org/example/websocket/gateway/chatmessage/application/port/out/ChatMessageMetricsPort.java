package org.example.websocket.gateway.chatmessage.application.port.out;

import org.example.websocket.gateway.chatmessage.application.exception.ChatMessageCommandFailureCode;

public interface ChatMessageMetricsPort {

    void recordSaveFailure(ChatMessageCommandFailureCode code);

    void recordHardDeleteFailure(ChatMessageCommandFailureCode code);
}
