package org.example.notification.application.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.common.dlq.application.port.out.DlqEventListPublishPort;
import org.example.notification.application.event.dlq.NotificationDlqEventList;
import org.example.notification.application.event.dlq.NotificationSaveDlqEvent;
import org.example.notification.application.exception.TemporaryNotificationPersistenceException;
import org.example.notification.application.port.out.NotificationCachePort;
import org.example.notification.application.port.out.NotificationPersistencePort;
import org.example.notification.application.event.NotificationSaveEvent;
import org.example.notification.domain.model.Notification;
import org.example.notification.domain.model.NotificationRecipient;
import org.example.notification.application.port.in.NotificationEventHandler;
import org.springframework.retry.annotation.Backoff;
import org.springframework.retry.annotation.Recover;
import org.springframework.retry.annotation.Retryable;
import org.springframework.stereotype.Service;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationEventService implements NotificationEventHandler {

    private final NotificationPersistencePort notificationPersistencePort;
    private final NotificationCachePort notificationCachePort;
    private final DlqEventListPublishPort dlqEventListPublishPort;

    /**
     * 수신자 묶음 하나를 저장한다. Mongo 트랜잭션 없이 upsert 만으로 재전달을 흡수한다(알림은 _id, 수신자는 (notificationId, receiverId)).
     * 같은 알림의 묶음마다 알림 본문을 다시 upsert 하지만 내용이 같다.
     */
    @Override
    @Retryable(
            retryFor = TemporaryNotificationPersistenceException.class,
            maxAttemptsExpression = "${notification.retry.max-attempts}",
            backoff = @Backoff(
                    delayExpression = "${notification.retry.backoff-delay-ms}",
                    multiplierExpression = "${notification.retry.backoff-multiplier}")
    )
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

    /** 재시도가 소진됐거나 재시도 대상이 아닌 실패는 DLQ 에 기록한다. 기록마저 실패하면 소비자로 올려 그 묶음을 건너뛰지 않게 한다. */
    @Recover
    public void recover(RuntimeException e, NotificationSaveEvent event, String txId) {
        String notificationId = event.getPayload().id();
        log.error(
                "[dlq] notification save failed. txId={}, notificationId={}, chunkIndex={}",
                txId,
                notificationId,
                event.getChunkIndex(),
                e
        );

        try {
            dlqEventListPublishPort.publish(NotificationDlqEventList.of(NotificationSaveDlqEvent.from(event, e.getMessage())));
        } catch (RuntimeException recoverEx) {
            log.error(
                    "[recover-fallback] notification save recover failed. txId={}, notificationId={}, chunkIndex={}, originalError={}",
                    txId,
                    notificationId,
                    event.getChunkIndex(),
                    e.getMessage(),
                    recoverEx
            );
            throw recoverEx;
        }
    }

    private void warmUpSafely(Notification notification) {
        try {
            notificationCachePort.warmUpAll(List.of(notification));
        } catch (RuntimeException e) {
            log.warn("[cache] notification warmUp(create) failed. id={}", notification.getId(), e);
        }
    }
}
