package org.example.common.exception;

/** 요청이 현재 자원 상태와 충돌한다(예: 고유해야 하는 값이 이미 있음). REST 는 409 로 내린다. */
public class ConflictException extends RuntimeException {

    public ConflictException(String message, Throwable cause) {
        super(message, cause);
    }
}
