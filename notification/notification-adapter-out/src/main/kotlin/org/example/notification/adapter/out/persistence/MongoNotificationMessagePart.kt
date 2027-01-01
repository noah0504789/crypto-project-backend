package org.example.notification.adapter.out.persistence

import org.example.notification.domain.model.NotificationMessagePart

data class MongoNotificationMessagePart(
    val text: String = "",
    val bold: Boolean,
    val lineBreakAfter: Boolean,
) {

    fun toDomain(): NotificationMessagePart = NotificationMessagePart(text, bold, lineBreakAfter)

    companion object {

        fun fromDomain(messagePart: NotificationMessagePart): MongoNotificationMessagePart =
            MongoNotificationMessagePart(messagePart.text, messagePart.bold, messagePart.lineBreakAfter)
    }
}
