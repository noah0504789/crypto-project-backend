package org.example.notification.application.port.in;

import org.example.notification.application.event.dlq.NotificationSaveDlqEvent;

public interface NotificationDlqHandler {

    void handle(NotificationSaveDlqEvent event);
}
