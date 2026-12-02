package org.example.chat.infra.cache;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.example.chat.cache.application.exception.ChatCacheRepairUnavailableException;
import org.example.chat.cache.application.port.out.CacheRepairPort;
import org.example.chat.exception.TemporaryChatPersistenceException;
import org.example.chat.infra.exception.MongoChatPersistenceExceptionTranslator;
import org.example.chat.infra.properties.ChatCacheRepairProperties;
import org.example.common.exception.DistributedLockInterruptedException;
import org.example.common.redisson.lock.DistributedLockAttempt;
import org.example.common.redisson.lock.DistributedLockExecutor;
import org.example.common.redisson.lock.DistributedLockPolicy;
import org.example.common.util.singleflight.SingleFlight;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.Supplier;

@Component
public class TwoStageCacheRepairAdapter implements CacheRepairPort {

    public static final String METRIC_NAME = "chat.cache.repair";

    private final SingleFlight singleFlight;
    private final DistributedLockExecutor distributedLockExecutor;
    private final Map<DistributedLockAttempt.Outcome, Counter> counters;
    private final Counter interruptedCounter;
    private final ChatCacheRepairProperties properties;

    public TwoStageCacheRepairAdapter(
            SingleFlight singleFlight,
            DistributedLockExecutor distributedLockExecutor,
            MeterRegistry registry,
            ChatCacheRepairProperties properties
    ) {
        this.singleFlight = singleFlight;
        this.distributedLockExecutor = distributedLockExecutor;
        this.properties = properties;
        this.counters = new EnumMap<>(DistributedLockAttempt.Outcome.class);
        this.counters.put(DistributedLockAttempt.Outcome.ACQUIRED, counter(registry, "lock_acquired"));
        this.counters.put(DistributedLockAttempt.Outcome.CONTENDED, counter(registry, "lock_contended_proceed"));
        this.counters.put(DistributedLockAttempt.Outcome.ERROR, counter(registry, "lock_error_proceed"));
        this.interruptedCounter = counter(registry, "lock_interrupted");
    }

    @Override
    public <T> T repair(String key, Supplier<T> recheckAndLoad) {
        try {
            return singleFlight.execute(key, () -> repairAcrossInstances(key, recheckAndLoad));
        } catch (ChatCacheRepairUnavailableException e) {
            throw e;
        } catch (RuntimeException e) {
            if (isTemporary(e)) {
                throw new ChatCacheRepairUnavailableException(key, properties.retryAfterSeconds(), e);
            }
            throw e;
        }
    }

    private boolean isTemporary(RuntimeException e) {
        return e instanceof TemporaryChatPersistenceException
                || MongoChatPersistenceExceptionTranslator.isTemporaryFailure(e);
    }

    private <T> T repairAcrossInstances(String key, Supplier<T> recheckAndLoad) {
        DistributedLockAttempt<T> attempt;
        try {
            attempt = distributedLockExecutor.tryExecute(key, recheckAndLoad, DistributedLockPolicy.CACHE_REPAIR);
        } catch (DistributedLockInterruptedException e) {
            interruptedCounter.increment();
            throw e;
        }
        counters.get(attempt.outcome()).increment();

        if (attempt.isAcquired()) {
            return attempt.value();
        }

        return recheckAndLoad.get();
    }

    private static Counter counter(MeterRegistry registry, String path) {
        return Counter.builder(METRIC_NAME)
                .description("Cache repair attempts by distributed lock path")
                .tag("path", path)
                .register(registry);
    }
}
