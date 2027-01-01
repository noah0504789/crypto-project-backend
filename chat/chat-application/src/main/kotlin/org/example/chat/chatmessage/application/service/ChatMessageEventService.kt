package org.example.chat.chatmessage.application.service

import org.example.chat.chatmessage.application.event.ChatMessagePersistEvent
import org.example.chat.chatmessage.application.event.dlq.ChatMessageDlqEventList
import org.example.chat.chatmessage.application.event.dlq.ChatMessagePersistDlqEvent
import org.example.chat.chatmessage.application.exception.DuplicateChatMessageException
import org.example.chat.chatmessage.application.mapper.ChatMessagePayloadMapper
import org.example.chat.chatmessage.application.port.`in`.ChatMessageEventHandler
import org.example.chat.chatmessage.application.port.out.ChatMessageMetricsPort
import org.example.chat.chatmessage.application.port.out.ChatMessagePersistencePort
import org.example.chat.chatmessage.domain.model.ChatMessage
import org.example.chat.chatroom.application.port.out.ChatRoomPersistencePort
import org.example.chat.exception.TemporaryChatPersistenceException
import org.example.common.dlq.application.port.out.DlqEventListPublishPort
import org.example.contract.chatmessage.ChatMessagePayload
import org.slf4j.LoggerFactory
import org.springframework.retry.annotation.Backoff
import org.springframework.retry.annotation.Recover
import org.springframework.retry.annotation.Retryable
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class ChatMessageEventService(
    private val chatMessagePersistencePort: ChatMessagePersistencePort,
    private val chatRoomPersistencePort: ChatRoomPersistencePort,
    private val dlqEventListPublishPort: DlqEventListPublishPort,
    private val metrics: ChatMessageMetricsPort,
) : ChatMessageEventHandler {

    private val log = LoggerFactory.getLogger(javaClass)

    @Retryable(
        retryFor = [TemporaryChatPersistenceException::class],
        noRetryFor = [DuplicateChatMessageException::class],
        maxAttemptsExpression = "\${chat.retry.max-attempts}",
        backoff = Backoff(
            delayExpression = "\${chat.retry.backoff-delay-ms}",
            multiplierExpression = "\${chat.retry.backoff-multiplier}",
        ),
    )
    @Transactional("chatMongoTransactionManager")
    override fun handle(event: ChatMessagePersistEvent, txId: String) {
        try {
            handlePersistence(event, txId)
        } catch (e: TemporaryChatPersistenceException) {
            metrics.recordRetryableFailure()
            throw e
        }
    }

    @Retryable(
        retryFor = [TemporaryChatPersistenceException::class],
        maxAttemptsExpression = "\${chat.retry.max-attempts}",
        backoff = Backoff(
            delayExpression = "\${chat.retry.backoff-delay-ms}",
            multiplierExpression = "\${chat.retry.backoff-multiplier}",
        ),
    )
    @Transactional("chatMongoTransactionManager")
    override fun handleBatch(events: List<ChatMessagePersistEvent>, txId: String) {
        if (events.isEmpty()) {
            return
        }

        try {
            handlePersistenceBatch(events)
        } catch (e: TemporaryChatPersistenceException) {
            metrics.recordRetryableFailure()
            throw e
        }
    }

    private fun handlePersistenceBatch(events: List<ChatMessagePersistEvent>) {
        val eventsById = events.distinctBy { it.payload.id }.associateBy { it.payload.id }
        val domainsById = eventsById.mapValues { (_, event) -> ChatMessagePayloadMapper.toDomain(event.payload) }

        val insertedIds = persistNewMessages(domainsById)
        repeat(events.size - insertedIds.size) { metrics.recordDuplicateMessage() }

        val insertedByRoom = insertedIds.map { eventsById.getValue(it) }.groupBy { it.payload.roomId }
        insertedByRoom.forEach { (roomId, inserted) ->
            val latest = domainsById.getValue(inserted.maxWith(LATEST_LAST).payload.id)

            metrics.recordRoomCounter {
                chatRoomPersistencePort.updateMessageState(roomId, inserted.size, latest.createdAtEpochMillis())
            }
        }

        metrics.recordCommittedBatch(insertedIds.size, insertedByRoom.size)
    }

    private fun persistNewMessages(domainsById: Map<String, ChatMessage>): Set<String> {
        val insertedIds = HashSet<String>()
        metrics.recordMessageInsert { insertedIds.addAll(chatMessagePersistencePort.saveAll(domainsById.values.toSet())) }

        return insertedIds
    }

    private fun handlePersistence(event: ChatMessagePersistEvent, txId: String) {
        val domain = ChatMessagePayloadMapper.toDomain(event.payload)

        try {
            metrics.recordMessageInsert { chatMessagePersistencePort.save(domain) }
        } catch (e: DuplicateChatMessageException) {
            metrics.recordDuplicateMessage()
            log.warn("[chat message] persist event already processed. txId={}, chatMessageId={}", txId, domain.id)
            return
        }

        metrics.recordRoomCounter {
            chatRoomPersistencePort.updateMessageState(domain.roomId, 1, domain.createdAtEpochMillis())
        }
        metrics.recordCommittedBatch(1, 1)
    }

    @Recover
    fun recover(e: RuntimeException, event: ChatMessagePersistEvent, txId: String) {
        recover(e, listOf(event), txId)
    }

    @Recover
    fun recover(e: RuntimeException, events: List<ChatMessagePersistEvent>, txId: String) {
        log.error("[dlq] chat message persist batch retry exhausted. txId={}, size={}", txId, events.size, e)

        events.forEach { publishPersistDlqEvent(it.payload, txId, e) }
    }

    private fun publishPersistDlqEvent(payload: ChatMessagePayload, txId: String, original: RuntimeException) {
        try {
            dlqEventListPublishPort.publish(
                ChatMessageDlqEventList.of(ChatMessagePersistDlqEvent(payload, original.message)),
            )
            metrics.recordDlqPublished()
        } catch (recoverEx: RuntimeException) {
            metrics.recordDlqPublishFailed()
            log.error(
                "[recover-fallback] {} failed. txId={}, originalError={}, recoverError={}, details={}",
                "chatmessage persist recover",
                txId,
                original.message,
                recoverEx.message,
                listOf(payload),
                recoverEx,
            )
            throw recoverEx
        }
    }

    private companion object {

        val LATEST_LAST: Comparator<ChatMessagePersistEvent> =
            compareBy({ it.payload.createdAt }, { it.payload.id })
    }
}
