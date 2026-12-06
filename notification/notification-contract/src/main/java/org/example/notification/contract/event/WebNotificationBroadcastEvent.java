package org.example.notification.contract.event;

public record WebNotificationBroadcastEvent(WebNotificationPayload payload, String notificationId, String partitionKey) {
    public static WebNotificationBroadcastEvent of(WebNotificationPayload payload, String notificationId, String partitionKey) {
        return new WebNotificationBroadcastEvent(payload, notificationId, partitionKey);
    }
}
