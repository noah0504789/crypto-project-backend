package org.example.outboxpoller.outbox

import jakarta.validation.Valid
import jakarta.validation.constraints.Positive
import org.example.common.outbox.domain.OutboxDispatchType
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.validation.annotation.Validated
import java.time.Duration

// 검증 애노테이션은 @field: 로 붙인다. 없으면 생성자 인자에만 붙어 검증되지 않는다.
@Validated
@ConfigurationProperties(prefix = "poller.outbox")
data class OutboxPollerProperties(
    @field:Valid val general: Item,
    @field:Valid val broadcast: Item,
) {

    fun get(dispatchType: OutboxDispatchType): Item = when (dispatchType) {
        OutboxDispatchType.GENERAL -> general
        OutboxDispatchType.BROADCAST -> broadcast
    }

    data class Item(
        val enabled: Boolean,
        @field:Positive val fixedDelayMs: Int,
        @field:Positive val batchSize: Int,
        @field:Positive val maxRetryCnt: Int,
        @field:Positive val retryDelayMs: Long,
    ) {
        val retryDelay: Duration get() = Duration.ofMillis(retryDelayMs)
    }
}
