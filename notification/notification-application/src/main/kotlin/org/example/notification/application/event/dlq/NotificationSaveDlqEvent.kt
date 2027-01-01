package org.example.notification.application.event.dlq

import com.fasterxml.jackson.annotation.JsonCreator
import com.fasterxml.jackson.annotation.JsonProperty
import org.example.common.dlq.domain.event.AbstractDlqEvent
import org.example.common.enums.KafkaMessageType
import org.example.common.enums.KafkaTopic
import org.example.common.event.RecoverableEvent
import org.example.common.outbox.domain.OutboxDomainType
import org.example.notification.application.event.NotificationSaveEvent
import org.example.notification.application.event.payload.NotificationPayload
import org.example.notification.application.event.payload.NotificationRecipientPayload
import org.example.notification.application.port.`in`.NotificationDlqHandler

class NotificationSaveDlqEvent @JsonCreator constructor(
    @JsonProperty("payload") val payload: NotificationPayload,
    @JsonProperty("recipients") recipients: List<NotificationRecipientPayload>?,
    @JsonProperty("chunkIndex") val chunkIndex: Int,
    @JsonProperty("errorMessage") errorMessage: String?,
) : AbstractDlqEvent(
    payload.id,
    "${payload.id}:$chunkIndex",
    KafkaTopic.NOTIFICATION.dlqTopicName,
    OutboxDomainType.NOTIFICATION,
    errorMessage,
),
    RecoverableEvent<NotificationDlqHandler> {

    val recipients: List<NotificationRecipientPayload> = recipients.orEmpty().toList()

    fun toSaveEvent(): NotificationSaveEvent = NotificationSaveEvent.from(payload, recipients, chunkIndex)

    override fun getMessageType(): String = KafkaMessageType.NOTIFICATION_SAVE_DLQ.value

    override fun handle(handler: NotificationDlqHandler) {
        handler.handle(this)
    }

    override fun toString(): String =
        "NotificationSaveDlqEvent(payload=$payload, recipients=$recipients, chunkIndex=$chunkIndex)"

    companion object {

        fun from(event: NotificationSaveEvent, errorMessage: String?): NotificationSaveDlqEvent =
            NotificationSaveDlqEvent(event.payload, event.recipients, event.chunkIndex, errorMessage)
    }
}
