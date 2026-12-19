package org.example.websocket.gateway.chatmessage.application.exception;

// 이름이 실패 ACK의 errorCode와 metrics code 태그로 그대로 나간다.
public enum ChatMessageCommandFailureCode {

    DEADLINE_EXCEEDED,
    CANCELLED,
    UNAVAILABLE,
    NOT_FOUND,
    INVALID_ARGUMENT,
    FAILED_PRECONDITION,
    INTERNAL,
    RESOURCE_EXHAUSTED,
    UNKNOWN;

    public boolean isRecordable() {
        return this != UNKNOWN;
    }
}
