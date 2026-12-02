package org.example.common.redisson.lock;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum DistributedLockPolicy {

    CACHE_WARM_UP(100L, 3_000L, 3, 30L),
    CACHE_REPAIR(490L, 3_000L, 0, 0L);

    private final long waitTimeMs;
    private final long leaseTimeMs;
    private final int retryAttempts;
    private final long retryDelayMs;
}
