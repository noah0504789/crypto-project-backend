package org.example.notification.adapter.`in`.web.dto

import org.example.notification.domain.model.NotificationMessagePart

data class NotificationMessagePartResponse(
    val text: String,
    val bold: Boolean,
    val lineBreakAfter: Boolean,
) {

    companion object {

        fun from(messagePart: NotificationMessagePart): NotificationMessagePartResponse =
            NotificationMessagePartResponse(messagePart.text, messagePart.bold, messagePart.lineBreakAfter)
    }
}
