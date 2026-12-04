package tx;

import org.example.common.tx.AfterCommitExecutor;
import org.example.common.tx.AfterRollbackExecutor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AfterRollbackExecutorUnitTest {

    @AfterEach
    void tearDown() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    @DisplayName("활성 트랜잭션이 없으면 실행하지 않는다")
    void doesNothing_whenNoActiveTransaction() {
        AtomicInteger count = new AtomicInteger();

        AfterRollbackExecutor.run(count::incrementAndGet);

        assertThat(count.get()).isZero();
    }

    @Test
    @DisplayName("롤백되거나 커밋 결과를 알 수 없으면 실행하고, 커밋되면 실행하지 않는다")
    void runsOnlyWhenNotCommitted() {
        assertThat(completeWith(TransactionSynchronization.STATUS_ROLLED_BACK)).isEqualTo(1);
        assertThat(completeWith(TransactionSynchronization.STATUS_UNKNOWN)).isEqualTo(1);
        assertThat(completeWith(TransactionSynchronization.STATUS_COMMITTED)).isZero();
    }

    @Test
    @DisplayName("실제 트랜잭션에서 커밋이 실패하면 실행된다")
    void runsWhenCommitFails() {
        RecordingTransactionManager manager = new RecordingTransactionManager("mongo", true);
        AtomicInteger count = new AtomicInteger();

        assertThatThrownBy(() -> new TransactionTemplate(manager).executeWithoutResult(status ->
                AfterRollbackExecutor.run(count::incrementAndGet)
        )).hasMessage("commit failed");

        assertThat(count.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("한 트랜잭션의 커밋 후 작업 안에서 다른 트랜잭션 매니저의 트랜잭션을 열고 커밋할 수 있다")
    void anotherManagersTransactionCanRunInAfterCommit() {
        RecordingTransactionManager mongo = new RecordingTransactionManager("mongo", false);
        RecordingTransactionManager jpa = new RecordingTransactionManager("jpa", false);
        AtomicInteger outerCompletions = new AtomicInteger();

        new TransactionTemplate(mongo).executeWithoutResult(status -> {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int completionStatus) {
                    outerCompletions.incrementAndGet();
                }
            });
            AfterCommitExecutor.run(() -> new TransactionTemplate(jpa).executeWithoutResult(inner -> { }));
        });

        assertThat(mongo.events).containsExactly("mongo:begin", "mongo:commit");
        assertThat(jpa.events).containsExactly("jpa:begin", "jpa:commit");
        assertThat(outerCompletions.get()).isEqualTo(1);
        assertThat(TransactionSynchronizationManager.isSynchronizationActive()).isFalse();
    }

    private int completeWith(int status) {
        TransactionSynchronizationManager.initSynchronization();
        AtomicInteger count = new AtomicInteger();
        try {
            AfterRollbackExecutor.run(count::incrementAndGet);
            TransactionSynchronizationManager.getSynchronizations().forEach(sync -> sync.afterCompletion(status));
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
        return count.get();
    }

    private static final class RecordingTransactionManager extends AbstractPlatformTransactionManager {

        private final String name;
        private final boolean failOnCommit;
        private final List<String> events = new ArrayList<>();

        private RecordingTransactionManager(String name, boolean failOnCommit) {
            this.name = name;
            this.failOnCommit = failOnCommit;
        }

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
            events.add(name + ":begin");
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            if (failOnCommit) {
                throw new IllegalStateException("commit failed");
            }
            events.add(name + ":commit");
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            events.add(name + ":rollback");
        }
    }
}
