package org.example.notification.application.event;

import org.example.common.outbox.domain.event.AbstractOutboxEvent;
import org.example.common.outbox.domain.event.AbstractOutboxEventList;
import org.example.notification.application.event.mapper.WebNotificationPayloadMapper;
import org.example.notification.application.event.payload.NotificationPayload;
import org.example.notification.application.event.payload.NotificationRecipientPayload;
import org.example.notification.contract.event.PriceAlertPayload;
import org.example.notification.contract.event.WebNotificationBroadcastEvent;
import org.example.notification.contract.event.WebNotificationPayload;
import org.example.notification.domain.model.Notification;

import org.example.common.outbox.domain.event.OutboxEnvelope;
import org.example.common.outbox.domain.OutboxDispatchType;
import org.example.common.outbox.domain.OutboxDomainType;
import org.example.common.enums.KafkaMessageType;
import org.example.common.enums.KafkaTopic;
import java.util.ArrayList;
import java.util.List;

public class NotificationEventList extends AbstractOutboxEventList {

    private NotificationEventList() {
        super();
    }

    public static NotificationEventList of(AbstractOutboxEvent... events) {
        return AbstractOutboxEventList.of(NotificationEventList::new, events);
    }

    /**
     * 저장 이벤트는 수신자를 recipientChunkSize 명씩 나눠 여러 건으로 낸다. 묶음마다 키가 달라 파티션에 흩어져 병렬로 저장된다.
     * 전달 이벤트는 게이트웨이가 수신자별로 라우팅하도록 수신자마다 1건이다.
     */
    public static NotificationEventList forPriceAlert(
            Notification notification,
            List<NotificationRecipientPayload> recipientPayloads,
            int recipientChunkSize,
            PriceAlertPayload priceAlertPayload
    ) {
        WebNotificationPayload webNotificationPayload =
                WebNotificationPayloadMapper.from(notification, priceAlertPayload);

        List<AbstractOutboxEvent> events = new ArrayList<>();
        NotificationPayload notificationPayload = NotificationPayload.from(notification);
        for (int from = 0, chunkIndex = 0; from < recipientPayloads.size(); from += recipientChunkSize, chunkIndex++) {
            int to = Math.min(from + recipientChunkSize, recipientPayloads.size());
            events.add(NotificationSaveEvent.from(notificationPayload, recipientPayloads.subList(from, to), chunkIndex));
        }
        recipientPayloads.stream()
                .map(NotificationRecipientPayload::receiverId)
                .map(receiverId -> new OutboxEnvelope<>(WebNotificationBroadcastEvent.of(
                        webNotificationPayload,
                        notification.getId(),
                        receiverId.toString()), KafkaMessageType.NOTIFICATION_WEB_BROADCAST.getValue(),
                        KafkaTopic.WEB_NOTIFICATION_BROADCAST.getTopicName(), notification.getId(), receiverId.toString(),
                        OutboxDispatchType.BROADCAST, OutboxDomainType.NOTIFICATION))
                .forEach(events::add);

        return of(events.toArray(AbstractOutboxEvent[]::new));
    }
}
