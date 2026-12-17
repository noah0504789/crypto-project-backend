package org.example.chat.infra.exception;

import org.example.common.mongo.exception.MongoTransientFailures;
import org.example.chat.chatmessage.domain.model.ChatMessage;
import org.example.chat.exception.ChatPersistenceException;
import org.example.chat.exception.TemporaryChatPersistenceException;
import org.example.chat.chatmessage.application.exception.DuplicateChatMessageException;
import org.example.chat.chatmessage.application.exception.ChatMessagePersistException;
import org.springframework.dao.DuplicateKeyException;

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
        return MongoTransientFailures.isTransient(t);
    }
}
