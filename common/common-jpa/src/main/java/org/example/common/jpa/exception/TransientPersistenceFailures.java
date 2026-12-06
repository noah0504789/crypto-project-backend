package org.example.common.jpa.exception;

import org.hibernate.exception.JDBCConnectionException;
import org.example.common.tx.TransientStorageFailures;



/**
 * 저장 실패가 재시도할 만한 일시 장애인지 판정한다. 저장소별 번역기가 이 판정을 공유해야 재시도 기준이 갈리지 않는다.
 */
public final class TransientPersistenceFailures {

    private TransientPersistenceFailures() {
    }

    public static boolean isTransient(Throwable cause) {
        if (TransientStorageFailures.isTransient(cause)) {
            return true;
        }
        for (Throwable current = cause; current != null; current = current.getCause()) {
            if (current instanceof JDBCConnectionException) {
                return true;
            }
        }
        return false;
    }
}
