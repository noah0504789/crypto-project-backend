package org.example.common.jpa.exception;

import org.hibernate.exception.JDBCConnectionException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.TransientDataAccessResourceException;

import java.sql.SQLTransientConnectionException;

import static org.assertj.core.api.Assertions.assertThat;

class TransientPersistenceFailuresUnitTest {

    @Test
    @DisplayName("TransientDataAccessException 계열이면 일시 장애다")
    void transientDataAccessException() {
        assertThat(TransientPersistenceFailures.isTransient(new TransientDataAccessResourceException("temporary"))).isTrue();
    }

    @Test
    @DisplayName("SQLTransientConnectionException 이면 일시 장애다")
    void sqlTransientConnectionException() {
        assertThat(TransientPersistenceFailures.isTransient(new SQLTransientConnectionException("connection"))).isTrue();
    }

    @Test
    @DisplayName("JDBCConnectionException 이면 일시 장애다")
    void jdbcConnectionException() {
        assertThat(TransientPersistenceFailures.isTransient(new JDBCConnectionException("jdbc connection", null))).isTrue();
    }

    @Test
    @DisplayName("Hikari 의 Connection is not available 메시지면 일시 장애다")
    void connectionNotAvailableMessage() {
        RuntimeException exception =
                new RuntimeException("HikariPool-1 - Connection is not available, request timed out after 30000ms.");

        assertThat(TransientPersistenceFailures.isTransient(exception)).isTrue();
    }

    @Test
    @DisplayName("원인 사슬 깊숙이 있어도 일시 장애로 본다")
    void deepCause() {
        // given
        RuntimeException exception = new RuntimeException(
                "outer",
                new IllegalStateException("middle", new SQLTransientConnectionException("connection"))
        );

        // when & then
        assertThat(TransientPersistenceFailures.isTransient(exception)).isTrue();
    }

    @Test
    @DisplayName("무관한 예외는 일시 장애가 아니다")
    void unrelatedException() {
        // given
        RuntimeException exception = new RuntimeException(
                "outer",
                new DataIntegrityViolationException("constraint violation")
        );

        // when & then
        assertThat(TransientPersistenceFailures.isTransient(exception)).isFalse();
    }

    @Test
    @DisplayName("메시지가 없는 예외와 null 도 일시 장애가 아니다")
    void nullMessageAndNullThrowable() {
        assertThat(TransientPersistenceFailures.isTransient(new RuntimeException())).isFalse();
        assertThat(TransientPersistenceFailures.isTransient(null)).isFalse();
    }
}
