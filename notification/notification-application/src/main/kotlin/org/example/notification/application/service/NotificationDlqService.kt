package org.example.notification.application.service

import org.example.notification.application.event.dlq.NotificationSaveDlqEvent
import org.example.notification.application.port.`in`.NotificationDlqHandler
import org.springframework.stereotype.Service

@Service
class NotificationDlqService(private val eventService: NotificationEventService) : NotificationDlqHandler {

    override fun handle(event: NotificationSaveDlqEvent) {
        eventService.handle(event.toSaveEvent(), event.sourceId)
    }
}
