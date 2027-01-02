package org.example.chat.infra.cache

import io.micrometer.core.instrument.Counter
import io.micrometer.core.instrument.MeterRegistry
import org.example.chat.cache.application.exception.ChatCacheRepairUnavailableException
import org.example.chat.cache.application.port.out.CacheRepairPort
import org.example.chat.exception.TemporaryChatPersistenceException
import org.example.chat.infra.exception.MongoChatPersistenceExceptionTranslator
import org.example.common.exception.DistributedLockInterruptedException
import org.example.common.redisson.lock.DistributedLockAttempt
import org.example.common.redisson.lock.DistributedLockExecutor
import org.example.common.redisson.lock.DistributedLockPolicy
import org.example.common.util.singleflight.SingleFlight
import org.springframework.stereotype.Component
import java.util.function.Supplier

@Component
class TwoStageCacheRepairAdapter(
    private val singleFlight: SingleFlight,
    private val distributedLockExecutor: DistributedLockExecutor,
    private val registry: MeterRegistry,
) : CacheRepairPort {

    private val counters = mapOf(
        DistributedLockAttempt.Outcome.ACQUIRED to counter("lock_acquired"),
        DistributedLockAttempt.Outcome.CONTENDED to counter("lock_contended_proceed"),
        DistributedLockAttempt.Outcome.ERROR to counter("lock_error_proceed"),
    )
    private val interruptedCounter = counter("lock_interrupted")

    override fun <T> repair(key: String, recheckAndLoad: Supplier<T>): T =
        try {
            singleFlight.execute(key) { repairAcrossInstances(key, recheckAndLoad) }
        } catch (e: ChatCacheRepairUnavailableException) {
            throw e
        } catch (e: RuntimeException) {
            throw if (isTemporary(e)) ChatCacheRepairUnavailableException(key, e) else e
        }

    private fun isTemporary(e: RuntimeException): Boolean =
        e is TemporaryChatPersistenceException || MongoChatPersistenceExceptionTranslator.isTemporaryFailure(e)

    private fun <T> repairAcrossInstances(key: String, recheckAndLoad: Supplier<T>): T {
        val attempt = try {
            distributedLockExecutor.tryExecute(key, recheckAndLoad, DistributedLockPolicy.CACHE_REPAIR)
        } catch (e: DistributedLockInterruptedException) {
            interruptedCounter.increment()
            throw e
        }
        counters.getValue(attempt.outcome).increment()

        return if (attempt.isAcquired) attempt.value else recheckAndLoad.get()
    }

    private fun counter(path: String): Counter =
        Counter.builder(METRIC_NAME)
            .description("Cache repair attempts by distributed lock path")
            .tag("path", path)
            .register(registry)

    companion object {

        const val METRIC_NAME = "chat.cache.repair"
    }
}
