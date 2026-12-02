package org.example.chat.infra.cache;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.example.common.redisson.lock.DistributedLockAttempt;
import org.example.common.redisson.lock.DistributedLockExecutor;
import org.example.common.redisson.lock.DistributedLockPolicy;
import org.example.common.util.singleflight.SingleFlight;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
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
        sut = new TwoStageCacheRepairAdapter(new SingleFlight(), distributedLockExecutor, registry);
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

    private double count(String path) {
        return registry.get(TwoStageCacheRepairAdapter.METRIC_NAME).tag("path", path).counter().count();
    }
}
