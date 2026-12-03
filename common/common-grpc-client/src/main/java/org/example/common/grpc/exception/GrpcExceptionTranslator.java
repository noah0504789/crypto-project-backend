package org.example.common.grpc.exception;

import io.grpc.Status;

public final class GrpcExceptionTranslator {

    private GrpcExceptionTranslator() {
    }

    public static GrpcClientException translate(Throwable t) {
        Status.Code grpcCode = Status.fromThrowable(t).getCode();

        GrpcFailureCode code = switch (grpcCode) {
            case DEADLINE_EXCEEDED -> GrpcFailureCode.DEADLINE_EXCEEDED;
            case CANCELLED -> GrpcFailureCode.CANCELLED;
            case UNAVAILABLE -> GrpcFailureCode.UNAVAILABLE;
            case NOT_FOUND -> GrpcFailureCode.NOT_FOUND;
            case INVALID_ARGUMENT -> GrpcFailureCode.INVALID_ARGUMENT;
            case FAILED_PRECONDITION -> GrpcFailureCode.FAILED_PRECONDITION;
            case INTERNAL -> GrpcFailureCode.INTERNAL;
            case RESOURCE_EXHAUSTED -> GrpcFailureCode.RESOURCE_EXHAUSTED;
            default -> GrpcFailureCode.UNKNOWN;
        };

        return new GrpcClientException(code, code.name(), t);
    }
}
