package org.example.notification.adapter.`in`.stream

import org.example.common.event.TypedPayload
import org.example.marketdetection.contract.event.PriceAlertDetectedEvent
import org.example.notification.application.service.command.PriceAlertNotificationCreateCommand

object PriceAlertDetectedEventMapper {

    fun toCommand(
        event: PriceAlertDetectedEvent,
        eventId: String,
        transactionId: String,
    ): PriceAlertNotificationCreateCommand = PriceAlertNotificationCreateCommand(
        eventId = eventId,
        code = event.code,
        price = event.price,
        occurredAtMs = event.occurredAtMs,
        avgInterval = event.avgInterval,
        avgPrice = event.avgPrice,
        changeRate = event.changeRate,
        threshold = event.threshold,
        typedPayload = toPayload(event),
        transactionId = transactionId,
    )

    private fun toPayload(event: PriceAlertDetectedEvent): TypedPayload = TypedPayload.builder()
        .put(PriceAlertDetectedPayloadKeys.CODE, event.code)
        .put(PriceAlertDetectedPayloadKeys.PRICE, event.price)
        .put(PriceAlertDetectedPayloadKeys.OCCURRED_AT_MS, event.occurredAtMs)
        .put(PriceAlertDetectedPayloadKeys.AVG_INTERVAL, event.avgInterval)
        .put(PriceAlertDetectedPayloadKeys.AVG_PRICE, event.avgPrice)
        .put(PriceAlertDetectedPayloadKeys.CHANGE_RATE, event.changeRate)
        .put(PriceAlertDetectedPayloadKeys.THRESHOLD, event.threshold)
        .build()
}
