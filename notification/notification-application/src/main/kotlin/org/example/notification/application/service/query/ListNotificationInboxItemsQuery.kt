package org.example.notification.application.service.query

import java.util.UUID

data class ListNotificationInboxItemsQuery(
    val receiverId: UUID,
    val lastRecipientId: String?,
    val lastDeliveredAtMs: Long?,
    val limit: Int,
) {

    fun hasNoCursor(): Boolean = lastRecipientId.isNullOrBlank() || lastDeliveredAtMs == null

    fun cursorDeliveredAtMs(): Long = lastDeliveredAtMs ?: 0L

    companion object {

        @JvmStatic
        fun firstPage(receiverId: UUID, limit: Int): ListNotificationInboxItemsQuery =
            ListNotificationInboxItemsQuery(receiverId, null, null, limit)

        @JvmStatic
        fun prevPage(
            receiverId: UUID,
            lastRecipientId: String?,
            lastDeliveredAtMs: Long?,
            limit: Int,
        ): ListNotificationInboxItemsQuery =
            ListNotificationInboxItemsQuery(receiverId, lastRecipientId, lastDeliveredAtMs, limit)
    }
}
