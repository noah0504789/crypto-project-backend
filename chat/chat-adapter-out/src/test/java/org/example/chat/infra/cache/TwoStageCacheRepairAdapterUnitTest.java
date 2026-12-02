package org.example.chat.infra.cache;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import com.mongodb.MongoExecutionTimeoutException;
import org.example.chat.cache.application.exception.ChatCacheRepairUnavailableException;
import org.example.chat.exception.TemporaryChatPersistenceException;
import org.example.chat.infra.properties.ChatCacheRepairProperties;
import org.example.common.exception.DistributedLockInterruptedException;
import org.example.common.redisson.lock.DistributedLockAttempt;
import org.example.common.redisson.lock.DistributedLockExecutor;
import org.example.common.redisson.lock.DistributedLockPolicy;
import org.example.common.util.singleflight.SingleFlight;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.UncategorizedMongoDbException;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class TwoStageCacheRepairAdapterUnitTest {

    private static final String KEY = "chatroom:findById:room-1";

    private DistributedLockExecutor distributedLockExecutor;
    private SimpleMeterRegistry registry;
    private TwoStageCacheRepairAdapter sut;

    private final AtomicInteger loads = new AtomicInteger();
    private final Supplier<String> recheckAndLoad = () -> {
        loads.incrementAndGet();
        return "loaded";
    };

    @BeforeEach
    void setUp() {
        distributedLockExecutor = mock(DistributedLockExecutor.class);
        registry = new SimpleMeterRegistry();
        sut = new TwoStageCacheRepairAdapter(
                new SingleFlight(),
                distributedLockExecutor,
                registry,
                new ChatCacheRepairProperties(Duration.ofMillis(400), Duration.ofSeconds(1))
        );
    }

    @Test
    @DisplayName("락을 잡으면 락 안에서 실행한 결과를 그대로 쓰고 다시 조회하지 않는다")
    void acquired() {
        // given
        given(distributedLockExecutor.tryExecute(eq(KEY), any(), eq(DistributedLockPolicy.CACHE_REPAIR)))
                .willReturn(DistributedLockAttempt.acquired("loaded-under-lock"));

        // when
        String result = sut.repair(KEY, recheckAndLoad);

        // then
        assertThat(result).isEqualTo("loaded-under-lock");
        assertThat(loads).hasValue(0);
        assertThat(count("lock_acquired")).isEqualTo(1.0);
    }

    @Test
    @DisplayName("다른 서버가 락을 쥐고 있어 못 잡으면 실패시키지 않고 락 없이 캐시 재확인·조회를 한다")
    void contendedProceeds() {
        // given
        given(distributedLockExecutor.tryExecute(eq(KEY), any(), eq(DistributedLockPolicy.CACHE_REPAIR)))
                .willReturn(DistributedLockAttempt.contended());

        // when
        String result = sut.repair(KEY, recheckAndLoad);

        // then
        assertThat(result).isEqualTo("loaded");
        assertThat(loads).hasValue(1);
        assertThat(count("lock_contended_proceed")).isEqualTo(1.0);
    }

    @Test
    @DisplayName("Redis 오류로 락을 못 잡아도 실패시키지 않고 락 없이 캐시 재확인·조회를 한다")
    void errorProceeds() {
        // given
        given(distributedLockExecutor.tryExecute(eq(KEY), any(), eq(DistributedLockPolicy.CACHE_REPAIR)))
                .willReturn(DistributedLockAttempt.error());

        // when
        String result = sut.repair(KEY, recheckAndLoad);

        // then
        assertThat(result).isEqualTo("loaded");
        assertThat(loads).hasValue(1);
        assertThat(count("lock_error_proceed")).isEqualTo(1.0);
    }

    @Test
    @DisplayName("락 대기 중 인터럽트되면 진행하지 않고 예외를 전파하며 lock_interrupted 를 센다")
    void interruptedIsCountedAndPropagated() {
        // given
        DistributedLockInterruptedException interrupted =
                new DistributedLockInterruptedException(KEY, new InterruptedException());
        given(distributedLockExecutor.tryExecute(eq(KEY), any(), eq(DistributedLockPolicy.CACHE_REPAIR)))
                .willThrow(interrupted);

        // when & then
        assertThatThrownBy(() -> sut.repair(KEY, recheckAndLoad)).isSameAs(interrupted);
        assertThat(loads).hasValue(0);
        assertThat(count("lock_interrupted")).isEqualTo(1.0);
    }

    @Test
    @DisplayName("조회가 시간 제한을 넘기면 Retry-After 를 실은 repair 일시 장애로 바꾼다")
    void queryTimeoutBecomesUnavailable() {
        // given
        UncategorizedMongoDbException timeout = new UncategorizedMongoDbException(
                "operation exceeded time limit",
                new MongoExecutionTimeoutException(50, "operation exceeded time limit")
        );
        given(distributedLockExecutor.tryExecute(eq(KEY), any(), eq(DistributedLockPolicy.CACHE_REPAIR)))
                .willThrow(timeout);

        // when & then
        assertThatThrownBy(() -> sut.repair(KEY, recheckAndLoad))
                .isInstanceOfSatisfying(ChatCacheRepairUnavailableException.class, e -> {
                    assertThat(e.getRetryAfterSeconds()).isEqualTo(1L);
                    assertThat(e).hasCause(timeout);
                });
    }

    @Test
    @DisplayName("이미 번역된 일시 장애도 repair 일시 장애로 바꾼다")
    void temporaryPersistenceBecomesUnavailable() {
        // given
        TemporaryChatPersistenceException temporary = new TemporaryChatPersistenceException("timeout", new RuntimeException());
        given(distributedLockExecutor.tryExecute(eq(KEY), any(), eq(DistributedLockPolicy.CACHE_REPAIR)))
                .willReturn(DistributedLockAttempt.error());
        Supplier<String> failingLoad = () -> {
            throw temporary;
        };

        // when & then
        assertThatThrownBy(() -> sut.repair(KEY, failingLoad))
                .isInstanceOf(ChatCacheRepairUnavailableException.class)
                .hasCause(temporary);
    }

    @Test
    @DisplayName("안쪽 repair 가 이미 바꾼 일시 장애는 다시 감싸지 않는다")
    void unavailableIsNotWrappedAgain() {
        // given
        ChatCacheRepairUnavailableException inner =
                new ChatCacheRepairUnavailableException("inner", 1L, new RuntimeException());
        given(distributedLockExecutor.tryExecute(eq(KEY), any(), eq(DistributedLockPolicy.CACHE_REPAIR)))
                .willThrow(inner);

        // when & then
        assertThatThrownBy(() -> sut.repair(KEY, recheckAndLoad)).isSameAs(inner);
    }

    @Test
    @DisplayName("일시 장애가 아닌 실패는 그대로 전파한다")
    void otherFailurePropagates() {
        // given
        IllegalStateException failure = new IllegalStateException("bug");
        given(distributedLockExecutor.tryExecute(eq(KEY), any(), eq(DistributedLockPolicy.CACHE_REPAIR)))
                .willThrow(failure);

        // when & then
        assertThatThrownBy(() -> sut.repair(KEY, recheckAndLoad)).isSameAs(failure);
    }

    @Test
    @DisplayName("락 시도에는 repair 키와 CACHE_REPAIR 정책을 그대로 넘긴다")
    void passesKeyAndPolicy() {
        // given
        given(distributedLockExecutor.tryExecute(eq(KEY), any(), eq(DistributedLockPolicy.CACHE_REPAIR)))
                .willReturn(DistributedLockAttempt.acquired("v"));

        // when
        sut.repair(KEY, recheckAndLoad);

        // then
        verify(distributedLockExecutor).tryExecute(eq(KEY), any(), eq(DistributedLockPolicy.CACHE_REPAIR));
    }

    @Test
    @DisplayName("같은 서버에 같은 키로 동시 요청이 몰려도 락 시도와 조회는 대표 1회뿐이고 모두 같은 값을 받는다")
    void concurrentRequestsShareOneAttempt() throws Exception {
        // given
        int requests = 5;
        CountDownLatch representativeEntered = new CountDownLatch(1);
        CountDownLatch releaseRepresentative = new CountDownLatch(1);

        given(distributedLockExecutor.tryExecute(eq(KEY), any(), eq(DistributedLockPolicy.CACHE_REPAIR)))
                .willAnswer(invocation -> {
                    representativeEntered.countDown();
                    releaseRepresentative.await(5, TimeUnit.SECONDS);
                    Supplier<String> supplier = invocation.getArgument(1);
                    return DistributedLockAttempt.acquired(supplier.get());
                });

        ExecutorService pool = Executors.newFixedThreadPool(requests);
        try {
            List<Future<String>> results = new ArrayList<>();
            results.add(pool.submit(() -> sut.repair(KEY, recheckAndLoad)));
            assertThat(representativeEntered.await(5, TimeUnit.SECONDS)).isTrue();

            List<Thread> waiters = new CopyOnWriteArrayList<>();
            for (int i = 1; i < requests; i++) {
                results.add(pool.submit(() -> {
                    waiters.add(Thread.currentThread());
                    return sut.repair(KEY, recheckAndLoad);
                }));
            }
            awaitAllWaiting(waiters, requests - 1);

            // when
            releaseRepresentative.countDown();

            // then
            for (Future<String> result : results) {
                assertThat(result.get(5, TimeUnit.SECONDS)).isEqualTo("loaded");
            }
        } finally {
            pool.shutdownNow();
        }

        verify(distributedLockExecutor, times(1)).tryExecute(eq(KEY), any(), eq(DistributedLockPolicy.CACHE_REPAIR));
        assertThat(loads).hasValue(1);
        assertThat(count("lock_acquired")).isEqualTo(1.0);
    }

    @Test
    @DisplayName("대표의 조회가 시간 제한을 넘기면 결과를 기다리던 요청도 같은 원인의 repair 일시 장애로 끝난다")
    void waitersEndWithRepresentativeTimeout() throws Exception {
        // given
        int requests = 3;
        CountDownLatch representativeEntered = new CountDownLatch(1);
        CountDownLatch releaseRepresentative = new CountDownLatch(1);
        UncategorizedMongoDbException timeout = new UncategorizedMongoDbException(
                "operation exceeded time limit",
                new MongoExecutionTimeoutException(50, "operation exceeded time limit")
        );

        given(distributedLockExecutor.tryExecute(eq(KEY), any(), eq(DistributedLockPolicy.CACHE_REPAIR)))
                .willAnswer(invocation -> {
                    representativeEntered.countDown();
                    releaseRepresentative.await(5, TimeUnit.SECONDS);
                    throw timeout;
                });

        ExecutorService pool = Executors.newFixedThreadPool(requests);
        List<Throwable> failures = new ArrayList<>();
        try {
            List<Future<String>> results = new ArrayList<>();
            results.add(pool.submit(() -> sut.repair(KEY, recheckAndLoad)));
            assertThat(representativeEntered.await(5, TimeUnit.SECONDS)).isTrue();

            List<Thread> waiters = new CopyOnWriteArrayList<>();
            for (int i = 1; i < requests; i++) {
                results.add(pool.submit(() -> {
                    waiters.add(Thread.currentThread());
                    return sut.repair(KEY, recheckAndLoad);
                }));
            }
            awaitAllWaiting(waiters, requests - 1);

            // when
            releaseRepresentative.countDown();

            for (Future<String> result : results) {
                try {
                    result.get(5, TimeUnit.SECONDS);
                } catch (ExecutionException e) {
                    failures.add(e.getCause());
                }
            }
        } finally {
            pool.shutdownNow();
        }

        // then
        assertThat(failures)
                .hasSize(requests)
                .allSatisfy(failure -> assertThat(failure)
                        .isInstanceOf(ChatCacheRepairUnavailableException.class)
                        .hasCause(timeout));
        verify(distributedLockExecutor, times(1)).tryExecute(eq(KEY), any(), eq(DistributedLockPolicy.CACHE_REPAIR));
        assertThat(loads).hasValue(0);
    }

    private void awaitAllWaiting(List<Thread> waiters, int expected) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            boolean allWaiting = waiters.size() == expected
                    && waiters.stream().allMatch(thread -> thread.getState() == Thread.State.WAITING);
            if (allWaiting) {
                return;
            }
            Thread.sleep(10);
        }
        throw new AssertionError("대기 요청이 대표의 결과를 기다리는 상태에 들어가지 않았다");
    }

    private double count(String path) {
        return registry.get(TwoStageCacheRepairAdapter.METRIC_NAME).tag("path", path).counter().count();
    }
}
