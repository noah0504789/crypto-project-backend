package org.example.notification.adapter.`in`.web.dto

data class NotificationCursor(
    val lastRecipientId: String?,
    val lastDeliveredAtMs: Long?,
) {

    fun isNull(): Boolean = lastRecipientId == null || lastDeliveredAtMs == null
}
