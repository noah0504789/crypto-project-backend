package org.example.common.tx;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 현재 트랜잭션이 커밋되지 못하고 끝나면(롤백·커밋 실패) 작업을 실행한다. 활성 트랜잭션이 없으면 아무것도 하지 않는다.
 *
 * <p>트랜잭션 밖 저장소(예: Redis)를 먼저 바꾼 뒤 트랜잭션이 실패했을 때 그 변경을 되돌리거나 무효화하는 데 쓴다.
 * 커밋 실패는 메서드가 끝난 뒤 프록시에서 나므로 메서드 안의 try/catch 로는 받을 수 없다.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class AfterRollbackExecutor {

    public static void run(Runnable action) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }

        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) {
                    action.run();
                }
            }
        });
    }
}
