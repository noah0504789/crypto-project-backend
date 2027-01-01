package org.example.chat.chatroom.application.service

import org.example.chat.chatroom.application.event.ChatRoomActiveEvent
import org.example.chat.chatroom.application.event.ChatRoomCacheDeleteEvent
import org.example.chat.chatroom.application.event.ChatRoomEventList
import org.example.chat.chatroom.application.event.ChatRoomInfoCacheInvalidateEvent
import org.example.chat.chatroom.application.event.ChatRoomMemberActivityCacheInvalidateEvent
import org.example.chat.chatroom.application.exception.ChatRoomEventPublishException
import org.example.chat.chatroom.application.exception.ChatRoomNotFoundException
import org.example.chat.chatroom.application.port.`in`.ChatRoomCommandUseCase
import org.example.chat.chatroom.application.port.`in`.PopularChatRoomRefreshUseCase
import org.example.chat.chatroom.application.port.out.ChatRoomCachePort
import org.example.chat.chatroom.application.port.out.ChatRoomIdGeneratorPort
import org.example.chat.chatroom.application.port.out.ChatRoomPersistencePort
import org.example.chat.chatroom.application.service.command.ChatRoomActivityCommand
import org.example.chat.chatroom.application.service.command.ChatRoomCreateCommand
import org.example.chat.chatroom.application.service.command.ChatRoomUpdateCommand
import org.example.chat.chatroom.domain.model.ChatRoom
import org.example.chat.chatroom.domain.model.ChatRoomCategory
import org.example.chat.exception.TemporaryChatPersistenceException
import org.example.common.outbox.application.port.out.OutboxEventListPublishPort
import org.example.common.outbox.domain.event.AbstractOutboxEvent
import org.example.common.outbox.exception.TemporaryOutboxPersistenceException
import org.example.common.time.Clock
import org.example.common.tx.AfterCommitExecutor
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.retry.annotation.Backoff
import org.springframework.retry.annotation.Retryable
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate

@Service
class ChatRoomCommandService(
    private val cache: ChatRoomCachePort,
    private val persistence: ChatRoomPersistencePort,
    private val idGenerator: ChatRoomIdGeneratorPort,
    private val outboxEventListPublishPort: OutboxEventListPublishPort,
    private val clock: Clock,
    @Qualifier("chatMongoRequiresNewTransactionTemplate") private val newTransaction: TransactionTemplate,
    private val popularChatRoomRefresh: PopularChatRoomRefreshUseCase,
) : ChatRoomCommandUseCase {

    private val log = LoggerFactory.getLogger(javaClass)

    @Retryable(
        retryFor = [TemporaryChatPersistenceException::class],
        maxAttemptsExpression = "\${chat.retry.max-attempts}",
        backoff = Backoff(
            delayExpression = "\${chat.retry.backoff-delay-ms}",
            multiplierExpression = "\${chat.retry.backoff-multiplier}",
        ),
    )
    @Transactional("chatMongoTransactionManager")
    override fun create(command: ChatRoomCreateCommand) {
        val id = idGenerator.generate()
        val domain = ChatRoom.create(
            id,
            command.hostId,
            command.title,
            command.description,
            command.category,
            clock.nowLocalDateTime(),
        )

        persistence.create(domain)

        AfterCommitExecutor.run {
            addToPopularIndexSafely(id, command.category, domain.popularity())
            cacheActivitySafely(id, command.hostId, 0L, 0L)
        }
    }

    override fun update(command: ChatRoomUpdateCommand) {
        val id = command.roomId
        val domain = findRoom(id)
        domain.validateHost(command.myUserId)

        persistence.updateRoomAndReturn(id, command.toPayload().toUpdateMap())

        val oldCategory = domain.category
        val newCategory = command.category
        if (newCategory == null || newCategory == oldCategory) {
            invalidateSafely(id, emptySet(), "chatroom update")
            return
        }

        invalidateSafely(id, setOfNotNull(oldCategory), "chatroom update")
        addToPopularIndexSafely(id, newCategory, domain.popularity())
    }

    override fun join(roomId: String, memberId: String): Boolean {
        if (!findRoom(roomId).addMember(memberId)) {
            return false
        }

        // 읽은 뒤 방이 닫혔으면(마지막 퇴장과 경합) 참여를 거절한다.
        if (!persistence.joinMembership(roomId, memberId)) {
            throw ChatRoomNotFoundException(roomId)
        }

        invalidateSafely(roomId, emptySet(), "chatroom join")

        return true
    }

    /**
     * 퇴장은 MongoDB 원자 연산으로 먼저 확정하고 캐시는 뒤에 지운다(Redis 장애와 무관하게 퇴장이 된다).
     * 마지막 참여자가 나가면 같은 연산에서 방을 닫고, 메시지·멤버십 정리는 정리 스케줄러가 한다.
     */
    override fun leave(roomId: String, memberId: String) {
        // 멤버 제거 전에 지워, 멤버 제거가 실패해도 다시 퇴장하면 처음부터 반복된다. 늦게 도는 삭제가 없어 재참여자의 새 멤버십을 지우지 않는다.
        persistence.deleteMembership(roomId, memberId)

        val result = persistence.leave(roomId, memberId).orElse(null)
        if (result == null) {
            // 중복 퇴장·이미 닫힌 방은 후속 처리를 반복하지 않는다. 없는 방만 알린다.
            findRoom(roomId)
            return
        }

        if (result.closed) {
            cacheDeleteSafely(roomId, result.category, result.title, result.memberIdsBeforeLeave)
            return
        }

        invalidateSafely(roomId, emptySet(), "chatroom leave")
        invalidateMemberActivitySafely(roomId, memberId)
    }

    override fun activity(command: ChatRoomActivityCommand) {
        val (roomId, memberId, lastMsgSeq, lastMsgMs) = command

        publish(roomId, "chatroom activity", ChatRoomActiveEvent(roomId, memberId, lastMsgSeq, lastMsgMs))
        cacheActivitySafely(roomId, memberId, lastMsgSeq, lastMsgMs)
    }

    override fun delete(roomId: String, myUserId: String) {
        val domain = findRoom(roomId)
        domain.validateHost(myUserId)

        // 방만 원자적으로 닫고(deleted=true, cleanupPending=true) 메시지·멤버십 정리는 정리 스케줄러에 맡긴다.
        if (!persistence.close(roomId)) {
            return
        }

        cacheDeleteSafely(roomId, domain.category!!, domain.title, domain.memberIds)
    }

    private fun findRoom(roomId: String): ChatRoom =
        persistence.findById(roomId).orElseThrow { ChatRoomNotFoundException(roomId) }

    // 방 명령은 Mongo 쓰기가 이미 커밋됐거나(create 의 afterCommit) 트랜잭션 밖이라, 발행 기록은 항상 새 트랜잭션으로 커밋한다.
    private fun publish(roomId: String, context: String, event: AbstractOutboxEvent) {
        val eventList = ChatRoomEventList.of(event)

        try {
            newTransaction.executeWithoutResult { outboxEventListPublishPort.publish(eventList) }
        } catch (e: TemporaryOutboxPersistenceException) {
            throw e
        } catch (e: Exception) {
            throw ChatRoomEventPublishException(roomId, context, e)
        }
    }

    // 쓰기 뒤 방 정보 캐시를 갱신하지 않고 지운다. 캐시는 최신이거나 없어야 하므로, 삭제가 실패하면 같은 삭제를 Outbox 로 재시도한다.
    private fun invalidateSafely(roomId: String, categories: Set<ChatRoomCategory>, context: String) {
        try {
            cache.invalidateRoom(roomId, categories)
        } catch (e: RuntimeException) {
            log.warn("[cache] chatroom invalidate failed. roomId={}, context={}", roomId, context, e)
            publish(roomId, "$context cache invalidate", ChatRoomInfoCacheInvalidateEvent(roomId, categories))
        }
    }

    // 인기방 목록은 재계산이 통째로 만드는 순위 스냅샷이다. 목록이 없으면(빈 카테고리·유실) MongoDB 기준으로 통째로 만든다.
    // 실패해도 다음 재계산까지 목록에 없을 뿐 틀린 값이 남지 않으므로 로그만 남긴다.
    private fun addToPopularIndexSafely(roomId: String, category: ChatRoomCategory, popularity: Double) {
        try {
            if (!cache.addToPopularIndex(roomId, category, popularity)) {
                popularChatRoomRefresh.rebuildIndex(category)
            }
        } catch (e: RuntimeException) {
            log.warn("[cache] chatroom popular index add failed. roomId={}, category={}", roomId, category, e)
        }
    }

    private fun cacheActivitySafely(roomId: String, memberId: String, lastMsgSeq: Long, lastMsgMs: Long) {
        try {
            cache.updateLastReadSeq(roomId, memberId, lastMsgSeq)
            cache.updateActivityScore(roomId, memberId, lastMsgMs)
        } catch (e: RuntimeException) {
            log.warn(
                "[cache] chatroom activity failed. roomId={}, memberId={}, lastMsgReadSeq={}, lastMsgCreatedAtMs={}",
                roomId, memberId, lastMsgSeq, lastMsgMs, e,
            )
            publish(
                roomId,
                "chatroom cache activity invalidate",
                ChatRoomMemberActivityCacheInvalidateEvent(roomId, memberId),
            )
        }
    }

    private fun invalidateMemberActivitySafely(roomId: String, memberId: String) {
        try {
            cache.invalidateMembershipActivity(roomId, memberId)
        } catch (e: RuntimeException) {
            log.warn(
                "[cache] chatroom member activity invalidate failed. roomId={}, memberId={}",
                roomId, memberId, e,
            )
            publish(
                roomId,
                "chatroom leave member activity invalidate",
                ChatRoomMemberActivityCacheInvalidateEvent(roomId, memberId),
            )
        }
    }

    private fun cacheDeleteSafely(
        roomId: String,
        category: ChatRoomCategory,
        title: String?,
        memberIds: Set<String>,
    ) {
        try {
            cache.deleteRoom(roomId, category, title, memberIds)
        } catch (e: RuntimeException) {
            log.warn("[cache] chatroom delete failed. roomId={}", roomId, e)
            publish(
                roomId,
                "chatroom cache delete fallback",
                ChatRoomCacheDeleteEvent(roomId, category, title, memberIds),
            )
        }
    }
}
