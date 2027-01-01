package org.example.notification.application.event.mapper

import org.example.notification.contract.event.PriceAlertPayload
import org.example.notification.contract.event.WebNotificationMessagePart
import org.example.notification.contract.event.WebNotificationPayload
import org.example.notification.domain.model.Notification

/**
 * 알림 도메인을 웹 푸시 계약으로 옮긴다.
 * 계약 타입은 도메인을 알 수 없어(contract → domain 의존 금지) 변환을 application 에 둔다.
 */
object WebNotificationPayloadMapper {

    @JvmStatic
    fun from(notification: Notification, data: PriceAlertPayload): WebNotificationPayload =
        WebNotificationPayload.withoutLink(
            notification.type.name,
            notification.title,
            notification.message,
            notification.createdAtMs,
            notification.messageParts.map { WebNotificationMessagePart(it.text, it.bold, it.lineBreakAfter) },
            data,
        )
}
