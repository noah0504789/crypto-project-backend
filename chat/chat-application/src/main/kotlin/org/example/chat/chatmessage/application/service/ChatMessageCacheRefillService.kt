package org.example.chat.chatmessage.application.service

import org.example.chat.chatmessage.application.event.ChatMessageCacheRefillEvent
import org.example.chat.chatmessage.application.event.dlq.ChatMessageCacheRefillDlqEvent
import org.example.chat.chatmessage.application.event.dlq.ChatMessageDlqEventList
import org.example.chat.chatmessage.application.mapper.ChatMessagePayloadMapper
import org.example.chat.chatmessage.application.port.`in`.ChatMessageCacheRefillHandler
import org.example.chat.chatmessage.application.port.out.ChatMessageCachePort
import org.example.chat.chatmessage.application.port.out.ChatMessagePersistencePort
import org.example.chat.chatmessage.application.service.result.ChatMessageStoredState
import org.example.chat.chatroom.application.port.out.ChatRoomPersistencePort
import org.example.chat.exception.TemporaryChatCacheException
import org.example.chat.exception.TemporaryChatPersistenceException
import org.example.common.dlq.application.port.out.DlqEventListPublishPort
import org.example.contract.chatmessage.ChatMessagePayload
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

@Service
class ChatMessageCacheRefillService(
    private val chatMessagePersistencePort: ChatMessagePersistencePort,
    private val chatRoomPersistencePort: ChatRoomPersistencePort,
    private val chatMessageCachePort: ChatMessageCachePort,
    private val dlqEventListPublishPort: DlqEventListPublishPort,
) : ChatMessageCacheRefillHandler {

    private val log = LoggerFactory.getLogger(javaClass)

    override fun handle(event: ChatMessageCacheRefillEvent, txId: String) {
        val payload = event.payload

        try {
            refill(payload)
        } catch (e: RuntimeException) {
            if (e is TemporaryChatCacheException || e is TemporaryChatPersistenceException) {
                log.warn(
                    "[cache] chat message refill will be retried. messageId={}, roomId={}, txId={}, error={}",
                    payload.id, payload.roomId, txId, e.message,
                )
                throw e
            }

            log.error(
                "[dlq] chat message refill failed. messageId={}, roomId={}, txId={}",
                payload.id, payload.roomId, txId, e,
            )
            dlqEventListPublishPort.publish(
                ChatMessageDlqEventList.of(ChatMessageCacheRefillDlqEvent(payload, e.message)),
            )
        }
    }

    fun refill(payload: ChatMessagePayload) {
        // Redis 가 죽어 있던 동안의 취소는 캐시에 삭제 표식을 남기지 못했을 수 있어 MongoDB 로 확인한다.
        val state = chatMessagePersistencePort.findStoredState(payload.id)
        if (state == ChatMessageStoredState.DELETED || chatRoomPersistencePort.findById(payload.roomId).isEmpty) {
            return
        }

        chatMessageCachePort.refill(ChatMessagePayloadMapper.toDomain(payload), state == ChatMessageStoredState.STORED)
    }
}
