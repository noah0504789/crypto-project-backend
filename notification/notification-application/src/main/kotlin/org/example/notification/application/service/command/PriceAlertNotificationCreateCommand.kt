package org.example.notification.application.service.command

import org.example.common.event.TypedPayload
import org.example.notification.contract.event.PriceAlertPayload

@JvmRecord
data class PriceAlertNotificationCreateCommand(
    val eventId: String,
    val code: String,
    val price: Double,
    val occurredAtMs: Long,
    val avgInterval: Int,
    val avgPrice: Double,
    val changeRate: Double,
    val threshold: String,
    val typedPayload: TypedPayload,
    val transactionId: String,
) {

    fun toPayload(): Map<String, Any> = typedPayload.toMap()

    fun toPriceAlertPayload(): PriceAlertPayload =
        PriceAlertPayload(code, price, avgPrice, avgInterval, changeRate, threshold, occurredAtMs)

    fun consumerName(): String = CONSUMER_NAME

    fun partitionKey(): String = "price-alert/$code/$threshold"

    companion object {
        const val CONSUMER_NAME = "notification.price-alert-detected"
    }
}
