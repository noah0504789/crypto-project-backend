package org.example.notification.adapter.out.id;

import lombok.RequiredArgsConstructor;
import org.example.common.id.ObjectIdGenerator;
import org.example.notification.application.port.out.PriceAlertNotificationIdGeneratorPort;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
@RequiredArgsConstructor
public class ObjectIdPriceAlertNotificationIdGeneratorAdapter implements PriceAlertNotificationIdGeneratorPort {

    private final ObjectIdGenerator objectIdGenerator;

    @Override
    public String notificationId(String eventId) {
        return objectIdGenerator.generateFrom("notification:" + eventId);
    }

    @Override
    public String recipientId(String notificationId, UUID receiverId) {
        return objectIdGenerator.generateFrom("recipient:" + notificationId + ":" + receiverId);
    }
}
