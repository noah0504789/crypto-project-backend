package org.example.chat.infra.exception;

import com.mongodb.MongoException;
import com.mongodb.MongoExecutionTimeoutException;
import org.example.chat.chatmessage.domain.model.ChatMessage;
import org.example.chat.exception.ChatPersistenceException;
import org.example.chat.exception.TemporaryChatPersistenceException;
import org.example.chat.chatmessage.application.exception.DuplicateChatMessageException;
import org.example.chat.chatmessage.application.exception.ChatMessagePersistException;
import org.example.common.jpa.exception.TransientPersistenceFailures;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.MongoTransactionException;

public final class MongoChatPersistenceExceptionTranslator {

    private MongoChatPersistenceExceptionTranslator() {
    }

    public static ChatPersistenceException translate(String message, Exception e) {
        if (isTemporaryFailure(e)) {
            return new TemporaryChatPersistenceException(message, e);
        }

        return new ChatPersistenceException(message, e);
    }

    public static ChatPersistenceException translateChatMessageSave(
            ChatMessage rollbackTarget,
            String message,
            Exception e
    ) {
        if (isDuplicateKey(e)) {
            return new DuplicateChatMessageException(message, e);
        }

        if (isTemporaryFailure(e)) {
            return new TemporaryChatPersistenceException(message, e);
        }

        return new ChatMessagePersistException(rollbackTarget, message, e);
    }

    public static boolean isDuplicateKey(Throwable t) {
        Throwable cur = t;

        while (cur != null) {
            if (cur instanceof DuplicateKeyException) {
                return true;
            }

            cur = cur.getCause();
        }

        return false;
    }

    /** 공통 일시 장애 판정에 Mongo 트랜잭션 실패와 조회 시간 제한(maxTime) 초과를 더한다. */
    public static boolean isTemporaryFailure(Throwable t) {
        return TransientPersistenceFailures.isTransient(t)
                || hasCause(t, MongoTransactionException.class)
                || hasCause(t, MongoExecutionTimeoutException.class)
                || hasTransientTransactionLabel(t);
    }

    /** 트랜잭션 안 쓰기 충돌(WriteConflict 112) 등은 드라이버가 이 라벨을 붙인다. 다시 하면 될 수 있는 실패다. */
    private static boolean hasTransientTransactionLabel(Throwable t) {
        Throwable cur = t;

        while (cur != null) {
            if (cur instanceof MongoException mongoException
                    && mongoException.hasErrorLabel(MongoException.TRANSIENT_TRANSACTION_ERROR_LABEL)) {
                return true;
            }

            cur = cur.getCause();
        }

        return false;
    }

    private static boolean hasCause(Throwable t, Class<? extends Throwable> type) {
        Throwable cur = t;

        while (cur != null) {
            if (type.isInstance(cur)) {
                return true;
            }

            cur = cur.getCause();
        }

        return false;
    }
}
