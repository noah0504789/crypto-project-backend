package org.example.chat.chatmessage.adapter.out.lock;

import org.example.common.redisson.lock.DistributedLockExecutor;
import org.example.common.redisson.lock.DistributedLockPolicy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class RedissonChatMessageRepairLockAdapterUnitTest {

    private DistributedLockExecutor distributedLockExecutor;
    private RedissonChatMessageRepairLockAdapter sut;

    @BeforeEach
    void setUp() {
        distributedLockExecutor = mock(DistributedLockExecutor.class);
        sut = new RedissonChatMessageRepairLockAdapter(distributedLockExecutor);
    }

    @Test
    @DisplayName("전달받은 키와 CACHE_WARM_UP 정책으로 분산락을 걸고 supplier 결과를 반환한다")
    void executeWithLockUsesCacheWarmUpPolicy() {
        // given
        String key = "chatmessage:listLatest:room-1:20";
        Supplier<String> supplier = () -> "loaded";

        given(distributedLockExecutor.execute(eq(key), any(), eq(DistributedLockPolicy.CACHE_WARM_UP)))
                .willAnswer(invocation -> invocation.<Supplier<?>>getArgument(1).get());

        // when
        String result = sut.executeWithLock(key, supplier);

        // then
        assertThat(result).isEqualTo("loaded");

        verify(distributedLockExecutor).execute(eq(key), any(), eq(DistributedLockPolicy.CACHE_WARM_UP));
    }
}
