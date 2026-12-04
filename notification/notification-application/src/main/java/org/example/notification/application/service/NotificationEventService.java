package org.example.notification.application.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.notification.application.port.out.NotificationCachePort;
import org.example.notification.application.port.out.NotificationPersistencePort;
import org.example.notification.application.event.NotificationSaveEvent;
import org.example.notification.domain.model.Notification;
import org.example.notification.domain.model.NotificationRecipient;
import org.example.notification.application.port.in.NotificationEventHandler;
import org.springframework.stereotype.Service;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationEventService implements NotificationEventHandler {

    private final NotificationPersistencePort notificationPersistencePort;
    private final NotificationCachePort notificationCachePort;

    /**
     * 수신자 묶음 하나를 저장한다. Mongo 트랜잭션 없이 upsert 만으로 재전달을 흡수한다(알림은 _id, 수신자는 (notificationId, receiverId)).
     * 같은 알림의 묶음마다 알림 본문을 다시 upsert 하지만 내용이 같다.
     */
    @Override
    public void handle(NotificationSaveEvent event, String txId) {
        Notification notification = event.getPayload().toDomain();
        List<NotificationRecipient> recipients = event.toRecipients();

        notificationPersistencePort.save(notification);
        notificationPersistencePort.saveRecipients(recipients);

        // 알림 정보는 불변이라 저장 직후 캐시에 올려 조회 콜드 miss 를 없앤다(warm-up 실패는 조회 lazy 적재로 흡수).
        warmUpSafely(notification);

        log.info(
                "[notification] Notification saved. txId={}, notificationId={}, chunkIndex={}, recipientCount={}",
                txId,
                notification.getId(),
                event.getChunkIndex(),
                recipients.size()
        );
    }

    private void warmUpSafely(Notification notification) {
        try {
            notificationCachePort.warmUpAll(List.of(notification));
        } catch (RuntimeException e) {
            log.warn("[cache] notification warmUp(create) failed. id={}", notification.getId(), e);
        }
    }
}
