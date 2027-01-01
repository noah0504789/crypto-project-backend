package org.example.notification.application.event.dlq

import org.example.common.dlq.domain.event.AbstractDlqEvent
import org.example.common.dlq.domain.event.AbstractDlqEventList

class NotificationDlqEventList private constructor() : AbstractDlqEventList() {

    companion object {

        fun of(vararg events: AbstractDlqEvent): NotificationDlqEventList = of(::NotificationDlqEventList, *events)
    }
}
