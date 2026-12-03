package org.example.common.grpc.exception;

public enum GrpcFailureCode {

    DEADLINE_EXCEEDED,
    CANCELLED,
    UNAVAILABLE,
    NOT_FOUND,
    INVALID_ARGUMENT,
    FAILED_PRECONDITION,
    INTERNAL,
    RESOURCE_EXHAUSTED,
    UNKNOWN;

    public boolean isRetryable() {
        return this == UNAVAILABLE;
    }

    public boolean isRecordable() {
        return this != UNKNOWN;
    }
}
