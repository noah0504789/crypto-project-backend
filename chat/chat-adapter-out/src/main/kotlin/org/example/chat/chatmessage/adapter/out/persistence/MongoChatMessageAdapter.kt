package org.example.chat.chatmessage.adapter.out.persistence

import org.bson.types.ObjectId
import org.example.chat.chatmessage.application.exception.DuplicateChatMessageException
import org.example.chat.chatmessage.application.port.out.ChatMessagePersistencePort
import org.example.chat.chatmessage.application.service.result.ChatMessageDeleteOutcome
import org.example.chat.chatmessage.application.service.result.ChatMessageStoredState
import org.example.chat.chatmessage.domain.model.ChatMessage
import org.example.chat.exception.InvalidResourceRequestException
import org.example.chat.infra.exception.MongoChatPersistenceExceptionTranslator
import org.example.common.time.Clock
import org.springframework.stereotype.Repository
import java.time.Instant
import java.util.Optional

@Repository
class MongoChatMessageAdapter(
    private val repository: MongoChatMessageRepository,
    private val clock: Clock,
) : ChatMessagePersistencePort {

    override fun listLatestMessages(roomId: String, limit: Int): List<ChatMessage> =
        execute("failed to list latest chat messages. roomId=$roomId") {
            repository.listLatestMessages(objectId(roomId, "roomId"), limit).map { it.toDomain() }
        }

    override fun listMessagesBefore(
        roomId: String,
        lastMsgId: String,
        lastCreatedAtMs: Long,
        limit: Int,
    ): List<ChatMessage> =
        execute("failed to list previous chat messages. roomId=$roomId, lastMsgId=$lastMsgId") {
            repository.listMessagesBefore(
                objectId(roomId, "roomId"),
                objectId(lastMsgId, "lastMsgId"),
                Instant.ofEpochMilli(lastCreatedAtMs),
                limit,
            ).map { it.toDomain() }
        }

    override fun save(chatMessage: ChatMessage): ChatMessage {
        val inserted = try {
            repository.insertIfAbsent(listOf(MongoChatMessage.fromDomain(chatMessage)))
        } catch (e: Exception) {
            throw MongoChatPersistenceExceptionTranslator.translateChatMessageSave(
                chatMessage,
                "failed to save chat message. messageId=${chatMessage.id}, roomId=${chatMessage.roomId}",
                e,
            )
        }
        if (inserted.isEmpty()) {
            throw DuplicateChatMessageException(
                "chat message already exists or was cancelled. messageId=${chatMessage.id}",
                null,
            )
        }

        return chatMessage
    }

    override fun saveAll(chatMessages: Set<ChatMessage>): Set<String> {
        if (chatMessages.isEmpty()) {
            return emptySet()
        }

        return execute("failed to save chat messages in batch. size=${chatMessages.size}") {
            chatMessages.forEach { objectId(it.id, "messageId") }

            repository.insertIfAbsent(chatMessages.map { MongoChatMessage.fromDomain(it) })
                .map { it.toHexString() }
                .toSet()
        }
    }

    override fun markDeleted(id: String, roomId: String): ChatMessageDeleteOutcome {
        val messageId = objectId(id, "messageId")
        val room = objectId(roomId, "roomId")

        try {
            return repository.markDeleted(messageId, room, clock.now())
                .map { if (it.deleted) ChatMessageDeleteOutcome.ALREADY_DELETED else ChatMessageDeleteOutcome.DELETED }
                .orElse(ChatMessageDeleteOutcome.NOT_FOUND)
        } catch (e: Exception) {
            if (MongoChatPersistenceExceptionTranslator.isDuplicateKey(e)) {
                throw InvalidResourceRequestException(
                    "chat message belongs to another room. messageId=$id, roomId=$roomId",
                )
            }
            throw MongoChatPersistenceExceptionTranslator.translate(
                "failed to mark chat message deleted. messageId=$id",
                e,
            )
        }
    }

    override fun findStoredState(id: String): ChatMessageStoredState {
        val messageId = objectId(id, "messageId")

        return execute("failed to find chat message state. messageId=$id") {
            repository.findById(messageId)
                .map { if (it.deleted) ChatMessageStoredState.DELETED else ChatMessageStoredState.STORED }
                .orElse(ChatMessageStoredState.NOT_STORED)
        }
    }

    override fun findLatestMessageExcluding(roomId: String, id: String): Optional<ChatMessage> =
        execute("failed to find latest excluding chat message. roomId=$roomId, messageId=$id") {
            repository.findLatestMessageExcluding(roomId, id).map { it.toDomain() }
        }

    private fun objectId(value: String, fieldName: String): ObjectId =
        try {
            ObjectId(value)
        } catch (e: IllegalArgumentException) {
            throw InvalidResourceRequestException("invalid ObjectId. field=$fieldName, value=$value")
        }

    private fun <T> execute(message: String, work: () -> T): T =
        try {
            work()
        } catch (e: InvalidResourceRequestException) {
            throw e
        } catch (e: Exception) {
            throw MongoChatPersistenceExceptionTranslator.translate(message, e)
        }
}
