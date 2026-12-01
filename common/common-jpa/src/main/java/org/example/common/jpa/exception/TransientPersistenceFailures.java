package org.example.common.jpa.exception;

import org.hibernate.exception.JDBCConnectionException;
import org.springframework.dao.TransientDataAccessException;

import java.sql.SQLTransientConnectionException;

/**
 * 저장 실패가 재시도할 만한 일시 장애인지 판정한다. 저장소별 번역기가 이 판정을 공유해야 재시도 기준이 갈리지 않는다.
 */
public final class TransientPersistenceFailures {

    /** Hikari 가 풀에서 커넥션을 받지 못했을 때의 메시지. 예외 타입으로 구분되지 않아 문자열로 본다. */
    private static final String CONNECTION_NOT_AVAILABLE = "Connection is not available";

    private TransientPersistenceFailures() {
    }

    public static boolean isTransient(Throwable t) {
        Throwable cur = t;

        while (cur != null) {
            if (cur instanceof TransientDataAccessException) {
                return true;
            }

            if (cur instanceof SQLTransientConnectionException) {
                return true;
            }

            if (cur instanceof JDBCConnectionException) {
                return true;
            }

            String message = cur.getMessage();
            if (message != null && message.contains(CONNECTION_NOT_AVAILABLE)) {
                return true;
            }

            cur = cur.getCause();
        }

        return false;
    }
}
