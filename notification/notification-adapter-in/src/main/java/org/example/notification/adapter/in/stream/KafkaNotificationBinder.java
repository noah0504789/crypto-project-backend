package org.example.notification.adapter.in.stream;

import lombok.extern.slf4j.Slf4j;
import org.example.common.enums.KafkaHeaderKey;
import org.example.common.event.HandleableEvent;
import org.example.common.event.TypedPayload;
import org.example.common.inbox.domain.event.AbstractInboxEvent;
import org.example.common.inbox.exception.DuplicateInboxException;
import org.example.marketdetection.contract.event.PriceAlertDetectedEvent;
import org.example.notification.application.port.in.PriceAlertNotificationCommandUseCase;
import org.example.notification.application.service.command.PriceAlertNotificationCreateCommand;
import org.example.notification.application.port.in.NotificationEventHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;

import java.util.function.Consumer;

@Slf4j
@Configuration
public class KafkaNotificationBinder {

    @Bean
    public Consumer<Message<HandleableEvent<NotificationEventHandler>>> notificationEventConsumer(NotificationEventHandler handler) {
        return message -> message.getPayload().handle(handler, message.getHeaders().get(KafkaHeaderKey.TRANSACTION_ID.value())+"");
    }

    @Bean
    public Consumer<Message<PriceAlertDetectedEvent>> priceAlertDetectedEventConsumer(PriceAlertNotificationCommandUseCase priceAlertNotificationCommandUseCase) {
        return message -> {
            PriceAlertDetectedEvent event = message.getPayload();
            String eventId = AbstractInboxEvent.readEventId(message);
            String transactionId = message.getHeaders().get(KafkaHeaderKey.TRANSACTION_ID.value()) + "";

            PriceAlertNotificationCreateCommand command =
                    PriceAlertNotificationCreateCommand.builder()
                            .eventId(eventId)
                            .code(event.code())
                            .price(event.price())
                            .occurredAtMs(event.occurredAtMs())
                            .avgInterval(event.avgInterval())
                            .avgPrice(event.avgPrice())
                            .changeRate(event.changeRate())
                            .threshold(event.threshold())
                            .typedPayload(toPayload(event))
                            .transactionId(transactionId)
                            .build();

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
    private TypedPayload toPayload(PriceAlertDetectedEvent event) {
        return TypedPayload.builder()
                .put(PriceAlertDetectedPayloadKeys.CODE, event.code())
                .put(PriceAlertDetectedPayloadKeys.PRICE, event.price())
                .put(PriceAlertDetectedPayloadKeys.OCCURRED_AT_MS, event.occurredAtMs())
                .put(PriceAlertDetectedPayloadKeys.AVG_INTERVAL, event.avgInterval())
                .put(PriceAlertDetectedPayloadKeys.AVG_PRICE, event.avgPrice())
                .put(PriceAlertDetectedPayloadKeys.CHANGE_RATE, event.changeRate())
                .put(PriceAlertDetectedPayloadKeys.THRESHOLD, event.threshold())
                .build();
    }
}
