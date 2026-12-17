package org.example.common.mongo.exception;

import com.mongodb.MongoException;
import com.mongodb.MongoExecutionTimeoutException;
import com.mongodb.MongoSocketException;
import com.mongodb.MongoTimeoutException;
import org.example.common.tx.TransientStorageFailures;
import org.springframework.data.mongodb.MongoTransactionException;

/** MongoDB 쓰기 실패 중 다시 시도하면 성공할 수 있는 것(쓰기 충돌·트랜잭션·연결·시간 초과)을 가린다. */
public final class MongoTransientFailures {

    private MongoTransientFailures() {
    }

    public static boolean isTransient(Throwable t) {
        if (TransientStorageFailures.isTransient(t)) {
            return true;
        }

        for (Throwable cur = t; cur != null; cur = cur.getCause()) {
            if (cur instanceof MongoTransactionException
                    || cur instanceof MongoSocketException
                    || cur instanceof MongoTimeoutException
                    || cur instanceof MongoExecutionTimeoutException) {
                return true;
            }

            // 트랜잭션 안 쓰기 충돌(WriteConflict 112) 등은 드라이버가 이 라벨을 붙인다.
            if (cur instanceof MongoException mongoException
                    && mongoException.hasErrorLabel(MongoException.TRANSIENT_TRANSACTION_ERROR_LABEL)) {
                return true;
            }
        }

        return false;
    }
}
