package org.example.common.redisson.lock;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.common.exception.DistributedLockInterruptedException;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Component;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

@Slf4j
@Component
@RequiredArgsConstructor
public class DistributedLockExecutor {

    private static final String LOCK_PREFIX = "lock:";
    private static final long ACQUIRE_RESULT_MARGIN_MS = 100L;

    private final RedissonClient redissonClient;

    /** 락을 못 잡아도 예외로 끝내지 않고 결과만 돌려준다. 잡지 못했을 때 진행 여부는 호출자가 정한다. */
    public <T> DistributedLockAttempt<T> tryExecute(String key, Supplier<T> supplier, DistributedLockPolicy lockPolicy) {
        RLock lock = redissonClient.getLock(LOCK_PREFIX + key);
        long threadId = Thread.currentThread().getId();
        CompletableFuture<Boolean> acquiring = lock
                .tryLockAsync(lockPolicy.getWaitTimeMs(), lockPolicy.getLeaseTimeMs(), TimeUnit.MILLISECONDS, threadId)
                .toCompletableFuture();

        boolean locked;
        try {
            locked = acquiring.get(lockPolicy.getWaitTimeMs() + ACQUIRE_RESULT_MARGIN_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            releaseIfAcquiredLater(acquiring, lock, threadId);
            throw new DistributedLockInterruptedException(key, e);
        } catch (ExecutionException | TimeoutException e) {
            releaseIfAcquiredLater(acquiring, lock, threadId);
            log.warn("[lock] try failed. key={}", key, e);
            return DistributedLockAttempt.error();
        }

        if (!locked) {
            return DistributedLockAttempt.contended();
        }

        T value;
        try {
            value = supplier.get();
        } finally {
            releaseQuietly(lock, key);
        }
        return DistributedLockAttempt.acquired(value);
    }

    /** 조회가 끝난 뒤 해제만 실패해도 결과를 버리지 않는다. 못 푼 락은 lease 가 지나면 풀린다. */
    private void releaseQuietly(RLock lock, String key) {
        try {
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        } catch (RuntimeException e) {
            log.warn("[lock] release failed. lease will expire. key={}", key, e);
        }
    }

    private void releaseIfAcquiredLater(CompletableFuture<Boolean> acquiring, RLock lock, long threadId) {
        acquiring.thenAccept(acquired -> {
            if (Boolean.TRUE.equals(acquired)) {
                lock.unlockAsync(threadId);
            }
        });
    }
}
