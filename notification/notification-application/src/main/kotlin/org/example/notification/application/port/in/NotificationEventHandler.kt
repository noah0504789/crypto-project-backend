package org.example.notification.application.port.`in`

import org.example.notification.application.event.NotificationSaveEvent

interface NotificationEventHandler {
    fun handle(event: NotificationSaveEvent, txId: String)
}
