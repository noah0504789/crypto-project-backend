package org.example.notification.application.service

import org.example.common.inbox.application.port.out.InboxRecordPort
import org.example.common.inbox.exception.DuplicateInboxException
import org.example.common.outbox.application.port.out.OutboxEventListPublishPort
import org.example.common.outbox.exception.TemporaryOutboxPersistenceException
import org.example.common.time.Clock
import org.example.notification.application.event.NotificationEventList
import org.example.notification.application.event.payload.NotificationRecipientPayload
import org.example.notification.application.exception.NotificationPersistException
import org.example.notification.application.port.`in`.PriceAlertNotificationCommandUseCase
import org.example.notification.application.port.out.PriceAlertNotificationIdGeneratorPort
import org.example.notification.application.port.out.PriceAlertRecipientQueryPort
import org.example.notification.application.service.command.PriceAlertNotificationCreateCommand
import org.example.notification.application.service.properties.PriceAlertNotificationProperties
import org.example.notification.domain.model.Notification
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class PriceAlertNotificationCommandService(
    private val clock: Clock,
    private val idGeneratorPort: PriceAlertNotificationIdGeneratorPort,
    private val priceAlertRecipientQueryPort: PriceAlertRecipientQueryPort,
    private val outboxEventListPublishPort: OutboxEventListPublishPort,
    private val inboxRecordPort: InboxRecordPort,
    private val properties: PriceAlertNotificationProperties,
) : PriceAlertNotificationCommandUseCase {

    @Transactional(
        transactionManager = "notificationMongoTransactionManager",
        rollbackFor = [DuplicateInboxException::class],
    )
    override fun create(command: PriceAlertNotificationCreateCommand) {
        inboxRecordPort.record(command.consumerName(), command.eventId)

        if (isStale(command.occurredAtMs)) {
            log.info(
                "Stale price alert event skipped. eventId={}, occurredAtMs={}, maxEventAge={}",
                command.eventId,
                command.occurredAtMs,
                properties.maxEventAge,
            )
            return
        }

        val receiverIds = priceAlertRecipientQueryPort.findReceiverIds(command.code, command.threshold)
        if (receiverIds.isEmpty()) {
            log.debug("Price alert event skipped because no recipients were found. eventId={}", command.eventId)
            return
        }

        val id = idGeneratorPort.notificationId(command.eventId)
        val createdAt = clock.nowLocalDateTime()
        val notification = Notification.createPriceAlert(
            id,
            command.code,
            command.price,
            command.avgPrice,
            command.avgInterval,
            command.changeRate,
            command.toPayload(),
            createdAt,
        )
        val recipientPayloads = NotificationRecipientPayload.forReceivers(id, receiverIds, createdAt) { receiverId ->
            idGeneratorPort.recipientId(id, receiverId)
        }

        publishNotificationEvents(
            NotificationEventList.forPriceAlert(
                notification,
                recipientPayloads,
                properties.recipientChunkSize,
                command.toPriceAlertPayload(),
            ),
        )
    }

    private fun isStale(occurredAtMs: Long): Boolean =
        occurredAtMs < clock.nowMs() - properties.maxEventAge.toMillis()

    private fun publishNotificationEvents(eventList: NotificationEventList) {
        try {
            outboxEventListPublishPort.publish(eventList)
        } catch (e: TemporaryOutboxPersistenceException) {
            throw e
        } catch (e: Exception) {
            throw NotificationPersistException("failed to publish notification events", e)
        }
    }

    private companion object {
        private val log = LoggerFactory.getLogger(PriceAlertNotificationCommandService::class.java)
    }
}
