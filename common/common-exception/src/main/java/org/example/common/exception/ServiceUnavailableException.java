package org.example.common.exception;

/** 잠시 뒤 다시 시도하면 될 수 있는 일시 장애. REST 는 503 + Retry-After 로 내린다. */
public class ServiceUnavailableException extends InfrastructureException {

    private final long retryAfterSeconds;

    public ServiceUnavailableException(String message, long retryAfterSeconds, Throwable cause) {
        super(message, cause);
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }
}
