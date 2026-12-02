package org.example.chat.infra.properties;

import org.example.chat.infra.config.MongoConfig;
import org.example.common.redisson.lock.DistributedLockPolicy;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ChatCacheRepairPropertiesUnitTest {

    private static final long LEASE_MS = DistributedLockPolicy.CACHE_REPAIR.getLeaseTimeMs();
    private static final long POOL_WAIT_MS = MongoConfig.CONNECTION_POOL_MAX_WAIT_MS;
    private static final int QUERIES = ChatCacheRepairProperties.MAX_QUERIES_PER_REPAIR;
    private static final Duration ONE_SECOND = Duration.ofSeconds(1);

    @Test
    @DisplayName("repair 최악 시간(쿼리 수 × (시간 제한 + 풀 대기))이 lease 보다 짧으면 만들어진다")
    void worstRepairShorterThanLease() {
        // given
        Duration largestAllowed = Duration.ofMillis((LEASE_MS - 1) / QUERIES - POOL_WAIT_MS);

        // when
        ChatCacheRepairProperties properties = new ChatCacheRepairProperties(largestAllowed, ONE_SECOND);

        // then
        assertThat(properties.queryTimeout()).isEqualTo(largestAllowed);
        assertThat(properties.retryAfterSeconds()).isEqualTo(1L);
    }

    @Test
    @DisplayName("쿼리 하나는 lease 보다 짧아도 repair 최악 시간이 lease 이상이면 기동을 막는다")
    void worstRepairNotShorterThanLease() {
        // given
        Duration perQueryShorterThanLease = Duration.ofMillis(LEASE_MS / QUERIES);

        // when & then
        assertThatThrownBy(() -> new ChatCacheRepairProperties(perQueryShorterThanLease, ONE_SECOND))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("query-timeout");
    }

    @Test
    @DisplayName("retry-after 가 1초 미만이면 Retry-After: 0 이 나가므로 기동을 막는다")
    void retryAfterBelowOneSecond() {
        // when & then
        assertThatThrownBy(() -> new ChatCacheRepairProperties(Duration.ofMillis(400), Duration.ofMillis(999)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("retry-after");
    }
}
