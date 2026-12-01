package org.example.notification.application.event;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;
import lombok.ToString;
import org.example.common.enums.KafkaMessageType;
import org.example.common.enums.KafkaTopic;
import org.example.common.event.HandleableEvent;
import org.example.common.outbox.domain.OutboxDomainType;
import org.example.common.outbox.domain.event.AbstractOutboxEvent;
import org.example.notification.application.event.payload.NotificationPayload;
import org.example.notification.application.event.payload.NotificationRecipientPayload;
import org.example.notification.application.port.in.NotificationEventHandler;
import org.example.notification.domain.model.NotificationRecipient;

import java.util.List;

@Getter
@ToString
public class NotificationSaveEvent extends AbstractOutboxEvent implements HandleableEvent<NotificationEventHandler> {

    private final NotificationPayload payload;
    private final List<NotificationRecipientPayload> recipients;
    private final int chunkIndex;

    @JsonCreator
    public NotificationSaveEvent(
            @JsonProperty("payload") NotificationPayload payload,
            @JsonProperty("recipients") List<NotificationRecipientPayload> recipients,
            @JsonProperty("chunkIndex") int chunkIndex
    ) {
        super(KafkaTopic.NOTIFICATION.getTopicName(), payload.id(), payload.id() + ":" + chunkIndex);
        this.payload = payload;
        this.recipients = recipients == null ? List.of() : List.copyOf(recipients);
        this.chunkIndex = chunkIndex;
    }

    public static NotificationSaveEvent from(
            NotificationPayload payload,
            List<NotificationRecipientPayload> recipients,
            int chunkIndex
    ) {
        return new NotificationSaveEvent(payload, recipients, chunkIndex);
    }

    public List<NotificationRecipient> toRecipients() {
        return recipients.stream()
                .map(NotificationRecipientPayload::toDomain)
                .toList();
    }

    @Override
    public void handle(NotificationEventHandler handler, String txId) {
        handler.handle(this, txId);
    }

    @Override
    public String getMessageType() {
        return KafkaMessageType.NOTIFICATION_SAVE.getValue();
    }

    @Override
    public OutboxDomainType getDomainType() {
        return OutboxDomainType.NOTIFICATION;
    }
}
