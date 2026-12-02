package org.example.chat.infra.properties;

import jakarta.validation.constraints.NotNull;
import org.example.chat.infra.config.MongoConfig;
import org.example.common.redisson.lock.DistributedLockPolicy;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * repair Mongo 조회의 시간 제한과 일시 장애 응답의 Retry-After.
 * repair 하나는 쿼리를 최대 {@value #MAX_QUERIES_PER_REPAIR}개(내 방 재생성: membership·방 목록·최신 메시지 집계) 순서대로 실행하고,
 * 쿼리마다 커넥션 풀 대기가 붙는다. 그 최악 시간이 {@code CACHE_REPAIR} lease 이상이면 조회 중 락이 풀려 다른 서버가 같은 조회를 하므로 기동을 막는다.
 */
@Validated
@ConfigurationProperties(prefix = "chat.cache-repair")
public record ChatCacheRepairProperties(@NotNull Duration queryTimeout, @NotNull Duration retryAfter) {

    public static final int MAX_QUERIES_PER_REPAIR = 3;

    public ChatCacheRepairProperties {
        long leaseTimeMs = DistributedLockPolicy.CACHE_REPAIR.getLeaseTimeMs();
        if (queryTimeout != null && worstRepairTimeMs(queryTimeout) >= leaseTimeMs) {
            throw new IllegalArgumentException(
                    "chat.cache-repair.query-timeout too long for CACHE_REPAIR lease. queryTimeout=" + queryTimeout
                            + ", worstRepairTimeMs=" + worstRepairTimeMs(queryTimeout) + ", leaseTimeMs=" + leaseTimeMs
            );
        }
        if (retryAfter != null && retryAfter.toSeconds() < 1) {
            throw new IllegalArgumentException(
                    "chat.cache-repair.retry-after must be at least 1s. retryAfter=" + retryAfter
            );
        }
    }

    public long retryAfterSeconds() {
        return retryAfter.toSeconds();
    }

    private static long worstRepairTimeMs(Duration queryTimeout) {
        return MAX_QUERIES_PER_REPAIR * (queryTimeout.toMillis() + MongoConfig.CONNECTION_POOL_MAX_WAIT_MS);
    }
}
