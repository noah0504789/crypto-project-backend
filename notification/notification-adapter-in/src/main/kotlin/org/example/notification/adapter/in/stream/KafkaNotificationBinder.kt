package org.example.notification.adapter.`in`.stream

import org.example.common.dlq.application.port.`in`.DlqRecordUseCase
import org.example.common.enums.KafkaHeaderKey
import org.example.common.event.HandleableEvent
import org.example.common.event.RecoverableEvent
import org.example.common.inbox.domain.event.InboxEventHeaders
import org.example.common.inbox.exception.DuplicateInboxException
import org.example.marketdetection.contract.event.PriceAlertDetectedEvent
import org.example.notification.application.port.`in`.NotificationDlqHandler
import org.example.notification.application.port.`in`.NotificationEventHandler
import org.example.notification.application.port.`in`.PriceAlertNotificationCommandUseCase
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.messaging.Message
import java.util.function.Consumer

@Configuration
class KafkaNotificationBinder {

    @Bean
    fun notificationEventConsumer(
        handler: NotificationEventHandler,
    ): Consumer<Message<HandleableEvent<NotificationEventHandler>>> = Consumer { message ->
        message.payload.handle(handler, message.header(KafkaHeaderKey.TRANSACTION_ID))
    }

    @Bean
    fun notificationDlqEventConsumer(
        handler: NotificationDlqHandler,
        dlqRecord: DlqRecordUseCase,
    ): Consumer<Message<RecoverableEvent<NotificationDlqHandler>>> = Consumer { message ->
        val dlqId = message.header(KafkaHeaderKey.DLQ_ID)
        val txId = message.header(KafkaHeaderKey.TRANSACTION_ID)

        try {
            message.payload.handle(handler)
        } catch (e: RuntimeException) {
            dlqRecord.fail(dlqId, e.message)
            log.error("[dlq] handling failed. dlqId={}, txId={}", dlqId, txId, e)
            return@Consumer
        }

        dlqRecord.complete(dlqId)
        log.debug("[dlq] mark completed. dlqId={}, txId={}", dlqId, txId)
    }

    @Bean
    fun priceAlertDetectedEventConsumer(
        priceAlertNotificationCommandUseCase: PriceAlertNotificationCommandUseCase,
    ): Consumer<Message<PriceAlertDetectedEvent>> = Consumer { message ->
        val eventId = InboxEventHeaders.readEventId(message)
        val transactionId = message.header(KafkaHeaderKey.TRANSACTION_ID)
        val command = PriceAlertDetectedEventMapper.toCommand(message.payload, eventId, transactionId)

        try {
            priceAlertNotificationCommandUseCase.create(command)
        } catch (e: DuplicateInboxException) {
            log.info("[inbox] Duplicate price alert event skipped. eventId={}", eventId)
        }
    }

    private fun Message<*>.header(key: KafkaHeaderKey): String = "${headers[key.value()]}"

    private companion object {
        private val log = LoggerFactory.getLogger(KafkaNotificationBinder::class.java)
    }
}
