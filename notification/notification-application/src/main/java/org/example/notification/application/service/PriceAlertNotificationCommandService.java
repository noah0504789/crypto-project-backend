package org.example.notification.application.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.common.time.Clock;
import org.example.common.inbox.application.port.out.InboxRecordPort;
import org.example.common.inbox.exception.DuplicateInboxException;
import org.example.common.outbox.application.port.out.OutboxEventListPublishPort;
import org.example.common.outbox.exception.TemporaryOutboxPersistenceException;
import org.example.notification.application.event.NotificationEventList;
import org.example.notification.application.event.payload.NotificationRecipientPayload;
import org.example.notification.application.port.in.PriceAlertNotificationCommandUseCase;
import org.example.notification.application.port.out.PriceAlertNotificationIdGeneratorPort;
import org.example.notification.application.port.out.PriceAlertRecipientQueryPort;
import org.example.notification.application.service.command.PriceAlertNotificationCreateCommand;
import org.example.notification.application.service.properties.PriceAlertNotificationProperties;
import org.example.notification.application.exception.NotificationPersistException;
import org.example.notification.domain.model.Notification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class PriceAlertNotificationCommandService implements PriceAlertNotificationCommandUseCase {

    private final Clock clock;
    private final PriceAlertNotificationIdGeneratorPort idGeneratorPort;
    private final PriceAlertRecipientQueryPort priceAlertRecipientQueryPort;
    private final OutboxEventListPublishPort outboxEventListPublishPort;
    private final InboxRecordPort inboxRecordPort;
    private final PriceAlertNotificationProperties properties;

    @Override
    @Transactional(
            transactionManager = "notificationMongoTransactionManager",
            rollbackFor = DuplicateInboxException.class
    )
    public void create(PriceAlertNotificationCreateCommand command) {
        inboxRecordPort.record(command.consumerName(), command.eventId());

        if (isStale(command.occurredAtMs())) {
            log.info(
                    "Stale price alert event skipped. eventId={}, occurredAtMs={}, maxEventAge={}",
                    command.eventId(), command.occurredAtMs(), properties.maxEventAge()
            );
            return;
        }

        List<UUID> receiverIds = priceAlertRecipientQueryPort.findReceiverIds(
                command.code(),
                command.threshold()
        );
        if (receiverIds.isEmpty()) {
            log.debug("Price alert event skipped because no recipients were found. eventId={}", command.eventId());
            return;
        }

        String id = idGeneratorPort.notificationId(command.eventId());
        LocalDateTime createdAt = clock.nowLocalDateTime();

        Notification notification = Notification.createPriceAlert(
                id,
                command.code(),
                command.price(),
                command.avgPrice(),
                command.avgInterval(),
                command.changeRate(),
                command.toPayload(),
                createdAt
        );

        List<NotificationRecipientPayload> recipientPayloads = NotificationRecipientPayload.forReceivers(
                notification.getId(),
                receiverIds,
                createdAt,
                receiverId -> idGeneratorPort.recipientId(id, receiverId)
        );

        publishNotificationEvents(NotificationEventList.forPriceAlert(
                notification,
                recipientPayloads,
                properties.recipientChunkSize(),
                command.toPriceAlertPayload()
        ));
    }

    private boolean isStale(Long occurredAtMs) {
        if (occurredAtMs == null) {
            return false;
        }

        long staleBoundaryMs = clock.nowMs() - properties.maxEventAge().toMillis();
        return occurredAtMs < staleBoundaryMs;
    }

    private void publishNotificationEvents(NotificationEventList eventList) {
        try {
            outboxEventListPublishPort.publish(eventList);
        } catch (TemporaryOutboxPersistenceException e) {
            throw e;
        } catch (Exception e) {
            throw new NotificationPersistException(
                    "failed to publish notification events",
                    e
            );
        }
    }
}
