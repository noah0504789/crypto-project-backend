package org.example.upbitconnector.adapter.out.upbit

import io.micrometer.core.instrument.MeterRegistry
import jakarta.annotation.PreDestroy
import org.example.upbitconnector.adapter.out.metrics.UpbitMetricNames
import org.example.upbitconnector.application.properties.UpbitProperties
import org.example.upbitconnector.application.service.UpbitTickerCollectService
import org.slf4j.LoggerFactory
import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.stereotype.Component
import reactor.core.Disposable
import reactor.core.publisher.Mono
import reactor.util.retry.Retry

@Component
@ConditionalOnProperty(prefix = "upbit.websocket", name = ["enabled"], havingValue = "true", matchIfMissing = true)
class UpbitTickerCollectStarter(
    private val collectService: UpbitTickerCollectService,
    private val properties: UpbitProperties,
    private val meterRegistry: MeterRegistry,
) : ApplicationRunner {

    @Volatile
    private var subscription: Disposable? = null

    override fun run(args: ApplicationArguments?) {
        subscription = collectContinuously().subscribe(null, ::logPermanentTermination)

        log.info("[upbit] ticker collect started.")
    }

    private fun collectContinuously(): Mono<Void> {
        val websocket = properties.websocket

        return Mono.defer { collectService.collect() }
            .doOnSuccess { logStreamCompleted() }
            .repeatWhen { completed -> completed.delayElements(websocket.reconnectMinBackoff) }
            .retryWhen(
                Retry.backoff(Long.MAX_VALUE, websocket.reconnectMinBackoff)
                    .maxBackoff(websocket.reconnectMaxBackoff)
                    .jitter(0.5)
                    .doBeforeRetry { signal -> logRetry(signal.totalRetries() + 1, signal.failure()) },
            )
            .then()
    }

    @PreDestroy
    fun stop() {
        val current = subscription ?: return

        current.dispose()
        subscription = null

        log.info("[upbit] ticker collect stopped.")
    }

    private fun logStreamCompleted() {
        countRestart(UpbitMetricNames.REASON_COMPLETED)

        log.warn("[upbit] ticker stream completed. restarting.")
    }

    private fun logRetry(attempts: Long, error: Throwable) {
        countRestart(UpbitMetricNames.REASON_ERROR)

        log.warn("[upbit] ticker collect retry. attempts={}", attempts, error)
    }

    // WebSocket 어댑터의 재연결 바깥에서 파이프라인이 통째로 다시 조립되는 횟수다.
    private fun countRestart(reason: String) {
        meterRegistry.counter(UpbitMetricNames.COLLECT_RESTART, UpbitMetricNames.TAG_REASON, reason).increment()
    }

    private fun logPermanentTermination(error: Throwable) {
        log.error("[upbit] ticker collect permanently terminated.", error)
    }

    private companion object {
        private val log = LoggerFactory.getLogger(UpbitTickerCollectStarter::class.java)
    }
}
