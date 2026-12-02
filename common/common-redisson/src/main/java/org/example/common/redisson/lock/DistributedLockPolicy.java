package org.example.common.redisson.lock;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum DistributedLockPolicy {

    CACHE_REPAIR(490L, 3_000L);

    private final long waitTimeMs;
    private final long leaseTimeMs;
}
