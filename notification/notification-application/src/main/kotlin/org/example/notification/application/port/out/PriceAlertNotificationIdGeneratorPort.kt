package org.example.notification.application.port.out

import java.util.UUID

/** 같은 탐지 이벤트를 다시 소비해도 같은 문서가 되도록 ID 를 입력에서 결정한다. */
interface PriceAlertNotificationIdGeneratorPort {

    fun notificationId(eventId: String): String

    fun recipientId(notificationId: String, receiverId: UUID): String
}
