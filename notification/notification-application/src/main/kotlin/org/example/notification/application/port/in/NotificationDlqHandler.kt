package org.example.notification.application.port.`in`

import org.example.notification.application.event.dlq.NotificationSaveDlqEvent

interface NotificationDlqHandler {
    fun handle(event: NotificationSaveDlqEvent)
}
