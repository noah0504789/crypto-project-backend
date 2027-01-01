package org.example.websocket.gateway.notification.application.service.command

import org.example.notification.contract.event.PriceAlertPayload
import org.example.notification.contract.event.WebNotificationMessagePart

data class WebNotificationCommand(
    val receiverId: String,
    val notificationId: String,
    val type: String,
    val title: String,
    val body: String,
    val createdAtMs: Long,
    val link: String?,
    val messageParts: List<WebNotificationMessagePart>,
    val data: PriceAlertPayload?,
)
