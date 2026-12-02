package org.example.common.redisson.lock;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.redisson.api.RFuture;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.redisson.client.RedisException;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class DistributedLockExecutorTryExecuteUnitTest {

    private static final String KEY = "chatroom:findById:1";
    private static final DistributedLockPolicy POLICY = DistributedLockPolicy.CACHE_REPAIR;

    private RLock lock;
    private CompletableFuture<Boolean> acquiring;
    private Supplier<String> supplier;
    private DistributedLockExecutor sut;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        RedissonClient redissonClient = mock(RedissonClient.class);
        RFuture<Boolean> lockFuture = mock(RFuture.class);
        lock = mock(RLock.class);
        acquiring = new CompletableFuture<>();
        supplier = mock(Supplier.class);

        when(redissonClient.getLock("lock:" + KEY)).thenReturn(lock);
        when(lock.tryLockAsync(eq(POLICY.getWaitTimeMs()), eq(POLICY.getLeaseTimeMs()), eq(TimeUnit.MILLISECONDS), anyLong()))
                .thenReturn(lockFuture);
        when(lockFuture.toCompletableFuture()).thenReturn(acquiring);

        sut = new DistributedLockExecutor(redissonClient);
    }

    @Test
    @DisplayName("락을 잡으면 supplier 를 실행하고 결과를 돌려준 뒤 락을 푼다")
    void acquired() {
        // given
        acquiring.complete(true);
        when(lock.isHeldByCurrentThread()).thenReturn(true);
        when(supplier.get()).thenReturn("loaded");

        // when
        DistributedLockAttempt<String> attempt = sut.tryExecute(KEY, supplier, POLICY);

        // then
        assertThat(attempt.outcome()).isEqualTo(DistributedLockAttempt.Outcome.ACQUIRED);
        assertThat(attempt.value()).isEqualTo("loaded");
        verify(lock).unlock();
    }

    @Test
    @DisplayName("대기 시간 안에 못 잡으면 예외 없이 CONTENDED 를 돌려주고 supplier 를 실행하지 않는다")
    void contended() {
        // given
        acquiring.complete(false);

        // when
        DistributedLockAttempt<String> attempt = sut.tryExecute(KEY, supplier, POLICY);

        // then
        assertThat(attempt.outcome()).isEqualTo(DistributedLockAttempt.Outcome.CONTENDED);
        verifyNoInteractions(supplier);
        verify(lock, never()).unlock();
    }

    @Test
    @DisplayName("Redis 오류면 예외 없이 ERROR 를 돌려주고 supplier 를 실행하지 않는다")
    void redisError() {
        // given
        acquiring.completeExceptionally(new RedisException("redis down"));

        // when
        DistributedLockAttempt<String> attempt = sut.tryExecute(KEY, supplier, POLICY);

        // then
        assertThat(attempt.outcome()).isEqualTo(DistributedLockAttempt.Outcome.ERROR);
        verifyNoInteractions(supplier);
    }

    @Test
    @DisplayName("응답이 대기 예산을 넘기면 ERROR 로 끝내고, 뒤늦게 잡힌 락은 바로 푼다")
    void slowResponse() {
        // when
        DistributedLockAttempt<String> attempt = sut.tryExecute(KEY, supplier, POLICY);
        acquiring.complete(true);

        // then
        assertThat(attempt.outcome()).isEqualTo(DistributedLockAttempt.Outcome.ERROR);
        verifyNoInteractions(supplier);
        verify(lock).unlockAsync(anyLong());
    }

    @Test
    @DisplayName("조회가 끝난 뒤 락 해제에서 Redis 오류가 나도 ACQUIRED 와 결과를 그대로 돌려준다")
    void releaseFailureKeepsResult() {
        // given
        acquiring.complete(true);
        when(lock.isHeldByCurrentThread()).thenReturn(true);
        doThrow(new RedisException("redis down")).when(lock).unlock();
        when(supplier.get()).thenReturn("loaded");

        // when
        DistributedLockAttempt<String> attempt = sut.tryExecute(KEY, supplier, POLICY);

        // then
        assertThat(attempt.outcome()).isEqualTo(DistributedLockAttempt.Outcome.ACQUIRED);
        assertThat(attempt.value()).isEqualTo("loaded");
    }

    @Test
    @DisplayName("락 보유 확인에서 Redis 오류가 나도 결과를 그대로 돌려준다")
    void heldCheckFailureKeepsResult() {
        // given
        acquiring.complete(true);
        when(lock.isHeldByCurrentThread()).thenThrow(new RedisException("redis down"));
        when(supplier.get()).thenReturn("loaded");

        // when
        DistributedLockAttempt<String> attempt = sut.tryExecute(KEY, supplier, POLICY);

        // then
        assertThat(attempt.outcome()).isEqualTo(DistributedLockAttempt.Outcome.ACQUIRED);
        assertThat(attempt.value()).isEqualTo("loaded");
    }

    @Test
    @DisplayName("락을 잡은 뒤 supplier 가 실패하고 해제까지 실패해도 supplier 의 예외를 전파한다")
    void supplierFailureWinsOverReleaseFailure() {
        // given
        acquiring.complete(true);
        when(lock.isHeldByCurrentThread()).thenReturn(true);
        doThrow(new RedisException("redis down")).when(lock).unlock();
        IllegalStateException failure = new IllegalStateException("load failed");
        when(supplier.get()).thenThrow(failure);

        // when & then
        assertThatThrownBy(() -> sut.tryExecute(KEY, supplier, POLICY)).isSameAs(failure);
    }

    @Test
    @DisplayName("락을 잡은 뒤 supplier 가 실패해도 락을 풀고 예외를 그대로 전파한다")
    void supplierFailure() {
        // given
        acquiring.complete(true);
        when(lock.isHeldByCurrentThread()).thenReturn(true);
        IllegalStateException failure = new IllegalStateException("load failed");
        when(supplier.get()).thenThrow(failure);

        // when & then
        assertThatThrownBy(() -> sut.tryExecute(KEY, supplier, POLICY)).isSameAs(failure);
        verify(lock).unlock();
    }
}
