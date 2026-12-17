package org.example.common.mongo.exception;

import com.mongodb.MongoException;
import com.mongodb.MongoExecutionTimeoutException;
import com.mongodb.MongoSocketException;
import com.mongodb.ServerAddress;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.mongodb.MongoTransactionException;

import static org.assertj.core.api.Assertions.assertThat;

class MongoTransientFailuresUnitTest {

    @Test
    @DisplayName("쓰기 충돌 라벨(TransientTransactionError)이 붙은 실패는 Spring 이 무엇으로 감싸도 일시 장애다")
    void writeConflictLabelIsTransient() {
        MongoException writeConflict = new MongoException(112, "WriteConflict");
        writeConflict.addLabel(MongoException.TRANSIENT_TRANSACTION_ERROR_LABEL);

        assertThat(MongoTransientFailures.isTransient(new DataIntegrityViolationException("wrapped", writeConflict))).isTrue();
    }

    @Test
    @DisplayName("연결·시간 초과·트랜잭션 실패와 Spring 일시 장애 예외는 일시 장애다")
    void connectionAndTimeoutFailuresAreTransient() {
        assertThat(MongoTransientFailures.isTransient(new MongoSocketException("reset", new ServerAddress()))).isTrue();
        assertThat(MongoTransientFailures.isTransient(new MongoExecutionTimeoutException(50, "maxTimeMS"))).isTrue();
        assertThat(MongoTransientFailures.isTransient(new MongoTransactionException("aborted"))).isTrue();
        assertThat(MongoTransientFailures.isTransient(new QueryTimeoutException("timeout"))).isTrue();
    }

    @Test
    @DisplayName("라벨 없는 무결성 위반 같은 영구 실패는 일시 장애가 아니다")
    void permanentFailureIsNotTransient() {
        assertThat(MongoTransientFailures.isTransient(new DataIntegrityViolationException("duplicate key"))).isFalse();
        assertThat(MongoTransientFailures.isTransient(new IllegalStateException("bad state"))).isFalse();
    }
}
