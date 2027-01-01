package org.example.notification.application.event

import com.fasterxml.jackson.annotation.JsonCreator
import com.fasterxml.jackson.annotation.JsonProperty
import org.example.common.enums.KafkaMessageType
import org.example.common.enums.KafkaTopic
import org.example.common.event.HandleableEvent
import org.example.common.outbox.domain.OutboxDomainType
import org.example.common.outbox.domain.event.AbstractOutboxEvent
import org.example.notification.application.event.payload.NotificationPayload
import org.example.notification.application.event.payload.NotificationRecipientPayload
import org.example.notification.application.port.`in`.NotificationEventHandler
import org.example.notification.domain.model.NotificationRecipient

class NotificationSaveEvent @JsonCreator constructor(
    @JsonProperty("payload") val payload: NotificationPayload,
    @JsonProperty("recipients") recipients: List<NotificationRecipientPayload>?,
    @JsonProperty("chunkIndex") val chunkIndex: Int,
) : AbstractOutboxEvent(KafkaTopic.NOTIFICATION.topicName, payload.id, "${payload.id}:$chunkIndex"),
    HandleableEvent<NotificationEventHandler> {

    val recipients: List<NotificationRecipientPayload> = recipients.orEmpty().toList()

    fun toRecipients(): List<NotificationRecipient> = recipients.map { it.toDomain() }

    override fun handle(handler: NotificationEventHandler, txId: String) {
        handler.handle(this, txId)
    }

    override fun getMessageType(): String = KafkaMessageType.NOTIFICATION_SAVE.value

    override fun getDomainType(): OutboxDomainType = OutboxDomainType.NOTIFICATION

    override fun toString(): String =
        "NotificationSaveEvent(payload=$payload, recipients=$recipients, chunkIndex=$chunkIndex)"

    companion object {

        @JvmStatic
        fun from(
            payload: NotificationPayload,
            recipients: List<NotificationRecipientPayload>,
            chunkIndex: Int,
        ): NotificationSaveEvent = NotificationSaveEvent(payload, recipients, chunkIndex)
    }
}
