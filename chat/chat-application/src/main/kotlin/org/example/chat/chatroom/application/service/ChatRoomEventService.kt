package org.example.chat.chatroom.application.service

import org.example.chat.chatroom.application.event.ChatRoomActiveEvent
import org.example.chat.chatroom.application.event.ChatRoomCacheDeleteEvent
import org.example.chat.chatroom.application.event.ChatRoomInfoCacheInvalidateEvent
import org.example.chat.chatroom.application.event.ChatRoomMemberActivityCacheInvalidateEvent
import org.example.chat.chatroom.application.event.dlq.ChatRoomActiveDlqEvent
import org.example.chat.chatroom.application.event.dlq.ChatRoomCacheDeleteDlqEvent
import org.example.chat.chatroom.application.event.dlq.ChatRoomDlqEventList
import org.example.chat.chatroom.application.event.dlq.ChatRoomInfoCacheInvalidateDlqEvent
import org.example.chat.chatroom.application.event.dlq.ChatRoomMemberActivityCacheInvalidateDlqEvent
import org.example.chat.chatroom.application.port.`in`.ChatRoomEventHandler
import org.example.chat.chatroom.application.port.out.ChatRoomCachePort
import org.example.chat.chatroom.application.port.out.ChatRoomPersistencePort
import org.example.chat.exception.TemporaryChatCacheException
import org.example.chat.exception.TemporaryChatPersistenceException
import org.example.common.dlq.application.port.out.DlqEventListPublishPort
import org.example.common.dlq.domain.event.AbstractDlqEvent
import org.slf4j.LoggerFactory
import org.springframework.retry.annotation.Backoff
import org.springframework.retry.annotation.Recover
import org.springframework.retry.annotation.Retryable
import org.springframework.stereotype.Service

@Retryable(
    retryFor = [TemporaryChatPersistenceException::class, TemporaryChatCacheException::class],
    maxAttemptsExpression = "\${chat.retry.max-attempts}",
    backoff = Backoff(
        delayExpression = "\${chat.retry.backoff-delay-ms}",
        multiplierExpression = "\${chat.retry.backoff-multiplier}",
    ),
)
@Service
class ChatRoomEventService(
    private val persistence: ChatRoomPersistencePort,
    private val cache: ChatRoomCachePort,
    private val dlqEventListPublishPort: DlqEventListPublishPort,
) : ChatRoomEventHandler {

    private val log = LoggerFactory.getLogger(javaClass)

    override fun handle(event: ChatRoomActiveEvent, txId: String) {
        // 닫힌 방의 늦은 읽음 이벤트는 반영할 곳이 없다. 반영하면 정리가 끝난 방에 멤버십이 다시 생긴다.
        if (persistence.findById(event.id).isEmpty) {
            return
        }

        persistence.activateMembership(event.id, event.memberId, event.lastMsgSeq)
    }

    override fun handle(event: ChatRoomCacheDeleteEvent, txId: String) {
        cache.deleteRoom(event.id, event.category, event.title, event.memberids)
    }

    override fun handle(event: ChatRoomMemberActivityCacheInvalidateEvent, txId: String) {
        cache.invalidateMembershipActivity(event.id, event.memberId)
    }

    override fun handle(event: ChatRoomInfoCacheInvalidateEvent, txId: String) {
        cache.invalidateRoom(event.id, event.categories)
    }

    @Recover
    fun recover(e: RuntimeException, event: ChatRoomActiveEvent, txId: String) {
        log.error(
            "[dlq] chatroom active retry exhausted. roomId={}, memberId={}, txId={}",
            event.id, event.memberId, txId, e,
        )
        publishDlqEvent(
            "chatroom active recover",
            txId,
            e,
            ChatRoomActiveDlqEvent(event.id, event.memberId, event.lastMsgSeq, event.lastMsgMs, e.message),
        )
    }

    @Recover
    fun recover(e: RuntimeException, event: ChatRoomCacheDeleteEvent, txId: String) {
        log.error("[dlq] chatroom cache delete retry exhausted. roomId={}, txId={}", event.id, txId, e)
        publishDlqEvent(
            "chatroom cache delete recover",
            txId,
            e,
            ChatRoomCacheDeleteDlqEvent(event.id, event.category, event.title, event.memberids, e.message),
        )
    }

    @Recover
    fun recover(e: RuntimeException, event: ChatRoomMemberActivityCacheInvalidateEvent, txId: String) {
        log.error(
            "[dlq] chatroom cache invalidate activity retry exhausted. roomId={}, memberId={}, txId={}",
            event.id, event.memberId, txId, e,
        )
        publishDlqEvent(
            "chatroom cache invalidate activity recover",
            txId,
            e,
            ChatRoomMemberActivityCacheInvalidateDlqEvent(event.id, event.memberId, e.message),
        )
    }

    @Recover
    fun recover(e: RuntimeException, event: ChatRoomInfoCacheInvalidateEvent, txId: String) {
        log.error("[dlq] chatroom cache invalidate retry exhausted. roomId={}, txId={}", event.id, txId, e)
        publishDlqEvent(
            "chatroom cache invalidate recover",
            txId,
            e,
            ChatRoomInfoCacheInvalidateDlqEvent(event.id, event.categories, e.message),
        )
    }

    private fun publishDlqEvent(context: String, txId: String, original: RuntimeException, event: AbstractDlqEvent) {
        try {
            dlqEventListPublishPort.publish(ChatRoomDlqEventList.of(event))
        } catch (recoverEx: RuntimeException) {
            log.error(
                "[recover-fallback] {} failed. txId={}, originalError={}, recoverError={}, details={}",
                context,
                txId,
                original.message,
                recoverEx.message,
                event,
                recoverEx,
            )
            throw recoverEx
        }
    }
}
