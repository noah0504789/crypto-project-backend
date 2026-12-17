package org.example.notification.application.exception;

/** 다시 시도하면 성공할 수 있는 MongoDB 저장 실패(연결·시간 초과·쓰기 충돌). 저장 소비자가 재시도한다. */
public class TemporaryNotificationPersistenceException extends NotificationPersistException {

    public TemporaryNotificationPersistenceException(String message, Throwable cause) {
        super(message, cause);
    }
}
