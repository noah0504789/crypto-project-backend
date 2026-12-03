package org.example.common.web.exception;

import org.example.common.exception.ErrorResponse;
import org.example.common.exception.InfrastructureException;
import org.example.common.exception.ServiceUnavailableException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerUnitTest {

    private final GlobalExceptionHandler sut = new GlobalExceptionHandler();

    @Test
    @DisplayName("일시 장애는 503 으로 내린다")
    void serviceUnavailable() {
        // when
        ResponseEntity<ErrorResponse> response = sut.handleServiceUnavailableException(
                new ServiceUnavailableException("repair failed", new RuntimeException("timeout"))
        );

        // then
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    }

    @Test
    @DisplayName("그 밖의 인프라 장애는 지금처럼 500 으로 내린다")
    void infrastructure() {
        // when
        ResponseEntity<ErrorResponse> response = sut.handleInfrastructureException(
                new InfrastructureException("mongo down")
        );

        // then
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
    }
}
