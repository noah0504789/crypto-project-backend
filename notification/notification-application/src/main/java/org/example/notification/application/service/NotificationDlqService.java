package org.example.notification.application.service;

import lombok.RequiredArgsConstructor;
import org.example.notification.application.event.dlq.NotificationSaveDlqEvent;
import org.example.notification.application.port.in.NotificationDlqHandler;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class NotificationDlqService implements NotificationDlqHandler {

    private final NotificationEventService eventService;

    @Override
    public void handle(NotificationSaveDlqEvent event) {
        eventService.handle(event.toSaveEvent(), event.getSourceId());
    }
}
