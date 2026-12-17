package org.example.notification.application.event.dlq;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;
import lombok.ToString;
import org.example.common.dlq.domain.event.AbstractDlqEvent;
import org.example.common.enums.KafkaMessageType;
import org.example.common.enums.KafkaTopic;
import org.example.common.event.RecoverableEvent;
import org.example.common.outbox.domain.OutboxDomainType;
import org.example.notification.application.event.NotificationSaveEvent;
import org.example.notification.application.event.payload.NotificationPayload;
import org.example.notification.application.event.payload.NotificationRecipientPayload;
import org.example.notification.application.port.in.NotificationDlqHandler;

import java.util.List;

@Getter
@ToString
public class NotificationSaveDlqEvent extends AbstractDlqEvent implements RecoverableEvent<NotificationDlqHandler> {

    private final NotificationPayload payload;
    private final List<NotificationRecipientPayload> recipients;
    private final int chunkIndex;

    @JsonCreator
    public NotificationSaveDlqEvent(
            @JsonProperty("payload") NotificationPayload payload,
            @JsonProperty("recipients") List<NotificationRecipientPayload> recipients,
            @JsonProperty("chunkIndex") int chunkIndex,
            @JsonProperty("errorMessage") String errorMessage
    ) {
        super(
                payload.id(),
                payload.id() + ":" + chunkIndex,
                KafkaTopic.NOTIFICATION.getDlqTopicName(),
                OutboxDomainType.NOTIFICATION,
                errorMessage
        );
        this.payload = payload;
        this.recipients = recipients == null ? List.of() : List.copyOf(recipients);
        this.chunkIndex = chunkIndex;
    }

    public static NotificationSaveDlqEvent from(NotificationSaveEvent event, String errorMessage) {
        return new NotificationSaveDlqEvent(event.getPayload(), event.getRecipients(), event.getChunkIndex(), errorMessage);
    }

    public NotificationSaveEvent toSaveEvent() {
        return NotificationSaveEvent.from(payload, recipients, chunkIndex);
    }

    @Override
    public String getMessageType() {
        return KafkaMessageType.NOTIFICATION_SAVE_DLQ.getValue();
    }

    @Override
    public void handle(NotificationDlqHandler handler) {
        handler.handle(this);
    }
}
