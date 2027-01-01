package org.example.chat.infra.exception

import org.example.chat.chatmessage.application.exception.ChatMessagePersistException
import org.example.chat.chatmessage.application.exception.DuplicateChatMessageException
import org.example.chat.chatmessage.domain.model.ChatMessage
import org.example.chat.exception.ChatPersistenceException
import org.example.chat.exception.TemporaryChatPersistenceException
import org.example.common.mongo.exception.MongoTransientFailures
import org.springframework.dao.DuplicateKeyException

object MongoChatPersistenceExceptionTranslator {

    @JvmStatic
    fun translate(message: String, e: Exception): ChatPersistenceException =
        if (isTemporaryFailure(e)) {
            TemporaryChatPersistenceException(message, e)
        } else {
            ChatPersistenceException(message, e)
        }

    @JvmStatic
    fun translateChatMessageSave(
        rollbackTarget: ChatMessage?,
        message: String,
        e: Exception,
    ): ChatPersistenceException = when {
        isDuplicateKey(e) -> DuplicateChatMessageException(message, e)
        isTemporaryFailure(e) -> TemporaryChatPersistenceException(message, e)
        else -> ChatMessagePersistException(rollbackTarget, message, e)
    }

    @JvmStatic
    fun isDuplicateKey(t: Throwable?): Boolean = generateSequence(t) { it.cause }.any { it is DuplicateKeyException }

    /** 공통 일시 장애 판정에 Mongo 트랜잭션 실패와 조회 시간 제한(maxTime) 초과를 더한다. */
    @JvmStatic
    fun isTemporaryFailure(t: Throwable?): Boolean = MongoTransientFailures.isTransient(t)
}
