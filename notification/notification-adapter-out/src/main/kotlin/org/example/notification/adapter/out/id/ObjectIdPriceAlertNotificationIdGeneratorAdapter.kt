package org.example.notification.adapter.out.id

import org.example.common.id.ObjectIdGenerator
import org.example.notification.application.port.out.PriceAlertNotificationIdGeneratorPort
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class ObjectIdPriceAlertNotificationIdGeneratorAdapter(
    private val objectIdGenerator: ObjectIdGenerator,
) : PriceAlertNotificationIdGeneratorPort {

    override fun notificationId(eventId: String): String = objectIdGenerator.generateFrom("notification:$eventId")

    override fun recipientId(notificationId: String, receiverId: UUID): String =
        objectIdGenerator.generateFrom("recipient:$notificationId:$receiverId")
}
