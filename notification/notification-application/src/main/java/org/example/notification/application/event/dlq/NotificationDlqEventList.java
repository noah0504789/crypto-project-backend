package org.example.notification.application.event.dlq;

import org.example.common.dlq.domain.event.AbstractDlqEvent;
import org.example.common.dlq.domain.event.AbstractDlqEventList;

public class NotificationDlqEventList extends AbstractDlqEventList {

    private NotificationDlqEventList() {
        super();
    }

    public static NotificationDlqEventList of(AbstractDlqEvent... events) {
        return AbstractDlqEventList.of(NotificationDlqEventList::new, events);
    }
}
