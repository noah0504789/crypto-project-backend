package org.example.common.outbox.adapter.out.mongo;

import com.mongodb.MongoException;
import com.mongodb.MongoExecutionTimeoutException;
import com.mongodb.MongoSocketException;
import com.mongodb.MongoTimeoutException;
import org.springframework.dao.TransientDataAccessException;

/** MongoDB 쓰기 실패 중 다시 시도하면 성공할 수 있는 것(쓰기 충돌·연결·시간 초과)을 가린다. */
public final class MongoTransientFailures {

    private MongoTransientFailures() {
    }

    public static boolean isTransient(Throwable t) {
        for (Throwable cur = t; cur != null; cur = cur.getCause()) {
            if (cur instanceof TransientDataAccessException
                    || cur instanceof MongoSocketException
                    || cur instanceof MongoTimeoutException
                    || cur instanceof MongoExecutionTimeoutException) {
                return true;
            }
            if (cur instanceof MongoException mongoException
                    && mongoException.hasErrorLabel(MongoException.TRANSIENT_TRANSACTION_ERROR_LABEL)) {
                return true;
            }
        }
        return false;
    }
}
