package org.example.notification.application.port.`in`

import org.example.notification.application.service.query.ListNotificationInboxItemsQuery
import org.example.notification.application.service.result.NotificationInboxItem

interface NotificationQueryUseCase {
    fun listInboxItems(query: ListNotificationInboxItemsQuery): List<NotificationInboxItem>
}
