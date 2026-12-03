package org.example.common.grpc.exception;

import io.grpc.Status;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.concurrent.CompletionException;

import static org.assertj.core.api.Assertions.assertThat;

class GrpcExceptionTranslatorUnitTest {

    @ParameterizedTest
    @EnumSource(value = Status.Code.class, names = {
            "DEADLINE_EXCEEDED",
            "CANCELLED",
            "UNAVAILABLE",
            "NOT_FOUND",
            "INVALID_ARGUMENT",
            "FAILED_PRECONDITION",
            "INTERNAL",
            "RESOURCE_EXHAUSTED"
    })
    @DisplayName("서버와 연결의 알려진 상태는 ACK 이름과 지표 분류를 보존한다")
    void translate_shouldPreserveKnownStatus(Status.Code status) {
        CompletionException error = new CompletionException(status.toStatus().withDescription("detail").asRuntimeException());

        GrpcClientException translated = GrpcExceptionTranslator.translate(error);

        assertThat(translated.getCode().name()).isEqualTo(status.name());
        assertThat(translated.getCode().isRecordable()).isTrue();
        assertThat(translated).hasMessage(status.name()).hasCause(error);
    }

    @ParameterizedTest
    @EnumSource(value = Status.Code.class, names = {"UNKNOWN", "PERMISSION_DENIED", "ABORTED"})
    @DisplayName("매핑 범위 밖 상태는 지표에 기록하지 않는 UNKNOWN으로 처리한다")
    void translate_shouldUseUnknownForUnmappedStatus(Status.Code status) {
        GrpcClientException translated = GrpcExceptionTranslator.translate(status.toStatus().asException());

        assertThat(translated.getCode()).isEqualTo(GrpcFailureCode.UNKNOWN);
        assertThat(translated.getCode().isRecordable()).isFalse();
    }

    @Test
    @DisplayName("gRPC 상태를 찾을 수 없는 예외는 UNKNOWN으로 처리한다")
    void translate_shouldUseUnknownForNonGrpcFailure() {
        IllegalStateException error = new IllegalStateException("unexpected");

        assertThat(GrpcExceptionTranslator.translate(error))
                .hasMessage("UNKNOWN")
                .hasCause(error);
    }
}
