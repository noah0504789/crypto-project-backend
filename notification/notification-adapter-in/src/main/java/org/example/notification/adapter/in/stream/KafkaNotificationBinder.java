package org.example.notification.adapter.in.stream;

import lombok.extern.slf4j.Slf4j;
import org.example.common.enums.KafkaHeaderKey;
import org.example.common.dlq.application.port.in.DlqRecordUseCase;
import org.example.common.event.HandleableEvent;
import org.example.common.event.RecoverableEvent;
import org.example.common.inbox.domain.event.InboxEventHeaders;
import org.example.common.inbox.exception.DuplicateInboxException;
import org.example.marketdetection.contract.event.PriceAlertDetectedEvent;
import org.example.notification.application.port.in.PriceAlertNotificationCommandUseCase;
import org.example.notification.application.service.command.PriceAlertNotificationCreateCommand;
import org.example.notification.application.port.in.NotificationDlqHandler;
import org.example.notification.application.port.in.NotificationEventHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageHeaders;

import java.util.function.Consumer;

@Slf4j
@Configuration
public class KafkaNotificationBinder {

    @Bean
    public Consumer<Message<HandleableEvent<NotificationEventHandler>>> notificationEventConsumer(NotificationEventHandler handler) {
        return message -> message.getPayload().handle(handler, message.getHeaders().get(KafkaHeaderKey.TRANSACTION_ID.value())+"");
    }

    @Bean
    public Consumer<Message<RecoverableEvent<NotificationDlqHandler>>> notificationDlqEventConsumer(
            NotificationDlqHandler handler,
            DlqRecordUseCase dlqRecord
    ) {
        return message -> {
            MessageHeaders headers = message.getHeaders();
            String dlqId = headers.get(KafkaHeaderKey.DLQ_ID.value()) + "";
            String txId = headers.get(KafkaHeaderKey.TRANSACTION_ID.value()) + "";

            try {
                message.getPayload().handle(handler);
            } catch (RuntimeException e) {
                dlqRecord.fail(dlqId, e.getMessage());

                log.error("[dlq] handling failed. dlqId={}, txId={}", dlqId, txId, e);
                return;
            }

            dlqRecord.complete(dlqId);

            log.debug("[dlq] mark completed. dlqId={}, txId={}", dlqId, txId);
        };
    }

    @Bean
    public Consumer<Message<PriceAlertDetectedEvent>> priceAlertDetectedEventConsumer(PriceAlertNotificationCommandUseCase priceAlertNotificationCommandUseCase) {
        return message -> {
            PriceAlertDetectedEvent event = message.getPayload();
            String eventId = InboxEventHeaders.readEventId(message);
            String transactionId = message.getHeaders().get(KafkaHeaderKey.TRANSACTION_ID.value()) + "";

            PriceAlertNotificationCreateCommand command =
                    PriceAlertDetectedEventMapper.toCommand(event, eventId, transactionId);

            try {
                priceAlertNotificationCommandUseCase.create(command);
            } catch (DuplicateInboxException e) {
                log.info(
                        "[inbox] Duplicate price alert event skipped. eventId={}",
                        eventId
                );
            }
        };
    }
}
