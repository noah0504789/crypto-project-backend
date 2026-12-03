package org.example.common.exception;

/** 잠시 뒤 다시 시도하면 될 수 있는 일시 장애. REST 는 503 으로 내린다. */
public class ServiceUnavailableException extends InfrastructureException {

    public ServiceUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
