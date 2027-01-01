package org.example.notification.domain.model

import org.example.common.time.ServiceTimeConverter
import java.time.LocalDateTime

class Notification private constructor(
    val id: String,
    val type: NotificationType,
    val title: String,
    val message: String,
    val messageParts: List<NotificationMessagePart>,
    val link: String?,
    val payload: Map<String, Any>,
    val isDeleted: Boolean,
    val deletedAt: LocalDateTime?,
    val createdAt: LocalDateTime?,
) {

    val createdAtMs: Long
        get() = ServiceTimeConverter.toEpochMillis(createdAt)

    companion object {

        @JvmStatic
        fun createPriceAlert(
            id: String,
            marketCode: String?,
            price: Double,
            averagePrice: Double,
            averageInterval: Int,
            changeRate: Double?,
            payload: Map<String, Any>?,
            createdAt: LocalDateTime,
        ): Notification {
            val alertMessage = PriceAlertMessage.create(marketCode, price, averagePrice, averageInterval, changeRate)

            return rehydrate(
                id = id,
                type = NotificationType.PRICE_ALERT,
                title = alertMessage.title(),
                message = alertMessage.message(),
                messageParts = alertMessage.messageParts,
                link = null,
                payload = payload,
                deleted = false,
                deletedAt = null,
                createdAt = createdAt,
            )
        }

        @JvmStatic
        fun rehydrate(
            id: String,
            type: NotificationType,
            title: String,
            message: String,
            messageParts: List<NotificationMessagePart>?,
            link: String?,
            payload: Map<String, Any>?,
            deleted: Boolean,
            deletedAt: LocalDateTime?,
            createdAt: LocalDateTime?,
        ): Notification = Notification(
            id,
            type,
            title,
            message,
            messageParts.orEmpty().toList(),
            link,
            payload.orEmpty().toMap(),
            deleted,
            deletedAt,
            createdAt,
        )
    }
}
