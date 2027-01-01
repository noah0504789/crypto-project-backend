package org.example.websocket.gateway.notification.adapter.out.stomp.payload

import org.example.notification.contract.event.PriceAlertPayload
import org.example.notification.contract.event.WebNotificationMessagePart
import org.example.websocket.gateway.notification.application.service.command.WebNotificationCommand

@JvmRecord
data class StompWebNotificationPayload(
    val notificationId: String,
    val type: String,
    val title: String,
    val body: String,
    val createdAtMs: Long,
    val link: String?,
    val messageParts: List<WebNotificationMessagePart>,
    val data: PriceAlertPayload?,
) {

    companion object {
        @JvmStatic
        fun from(command: WebNotificationCommand) = StompWebNotificationPayload(
            notificationId = command.notificationId,
            type = command.type,
            title = command.title,
            body = command.body,
            createdAtMs = command.createdAtMs,
            link = command.link,
            messageParts = command.messageParts,
            data = command.data,
        )
    }
}
