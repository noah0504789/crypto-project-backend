package org.example.notification.application.event

import org.example.common.enums.KafkaMessageType
import org.example.common.enums.KafkaTopic
import org.example.common.outbox.domain.OutboxDispatchType
import org.example.common.outbox.domain.OutboxDomainType
import org.example.common.outbox.domain.event.AbstractOutboxEvent
import org.example.common.outbox.domain.event.AbstractOutboxEventList
import org.example.common.outbox.domain.event.OutboxEnvelope
import org.example.notification.application.event.mapper.WebNotificationPayloadMapper
import org.example.notification.application.event.payload.NotificationPayload
import org.example.notification.application.event.payload.NotificationRecipientPayload
import org.example.notification.contract.event.PriceAlertPayload
import org.example.notification.contract.event.WebNotificationBroadcastEvent
import org.example.notification.contract.event.WebNotificationPayload
import org.example.notification.domain.model.Notification

class NotificationEventList private constructor() : AbstractOutboxEventList() {

    companion object {

        /**
         * 저장 이벤트는 수신자를 recipientChunkSize 명씩 나눠 여러 건으로 낸다. 묶음마다 키가 달라 파티션에 흩어져 병렬로 저장된다.
         * 전달 이벤트는 게이트웨이가 수신자별로 라우팅하도록 수신자마다 1건이다.
         */
        @JvmStatic
        fun forPriceAlert(
            notification: Notification,
            recipientPayloads: List<NotificationRecipientPayload>,
            recipientChunkSize: Int,
            priceAlertPayload: PriceAlertPayload,
        ): NotificationEventList {
            val notificationPayload = NotificationPayload.from(notification)
            val saveEvents = recipientPayloads.chunked(recipientChunkSize).mapIndexed { chunkIndex, recipients ->
                NotificationSaveEvent.from(notificationPayload, recipients, chunkIndex)
            }

            val webNotificationPayload = WebNotificationPayloadMapper.from(notification, priceAlertPayload)
            val webEvents = recipientPayloads.map {
                webEvent(webNotificationPayload, notification.id, it.receiverId.toString())
            }

            val events: List<AbstractOutboxEvent> = saveEvents + webEvents

            return of(::NotificationEventList, *events.toTypedArray())
        }

        private fun webEvent(
            payload: WebNotificationPayload,
            notificationId: String,
            receiverId: String,
        ): AbstractOutboxEvent = OutboxEnvelope(
            WebNotificationBroadcastEvent.of(payload, notificationId, receiverId),
            KafkaMessageType.NOTIFICATION_WEB_BROADCAST.value,
            KafkaTopic.WEB_NOTIFICATION_BROADCAST.topicName,
            notificationId,
            receiverId,
            OutboxDispatchType.BROADCAST,
            OutboxDomainType.NOTIFICATION,
        )
    }
}
