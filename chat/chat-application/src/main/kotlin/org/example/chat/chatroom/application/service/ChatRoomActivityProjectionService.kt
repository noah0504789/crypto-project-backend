package org.example.chat.chatroom.application.service

import org.example.chat.chatroom.application.port.`in`.ChatRoomActivityProjectionUseCase
import org.example.chat.chatroom.application.port.out.ChatRoomActivityProjectionMetricsPort
import org.example.chat.chatroom.application.port.out.ChatRoomActivityProjectionPort
import org.example.chat.chatroom.application.port.out.ChatRoomPersistencePort
import org.example.chat.chatroom.application.properties.ChatRoomActivityProjectionProperties
import org.example.chat.chatroom.application.service.result.ChatRoomActivityClaim
import org.example.chat.chatroom.application.service.result.ChatRoomMemberActivity
import org.example.chat.chatroom.domain.model.ChatRoom
import org.example.chat.chatroom.domain.service.MyChatRoomScoreCalculator
import org.example.common.time.Clock
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

/**
 * 메시지마다 방 멤버 전원의 정렬 점수를 갱신하지 않고, dirty 로 표시된 방을 주기적으로 한 번씩만
 * 반영한다. 같은 방에 메시지 100건이 몰려도 멤버 갱신은 flush 한 번으로 끝나므로 쓰기량이
 * 메시지 수가 아니라 flush 한 방 수에 비례한다.
 *
 * 사실 기준은 Mongo 다 — 방 watermark `lastMsgSeq` 와 membership 의 `lastMsgReadSeq`.
 * Redis `last_read` hash 는 그 값을 실시간으로 읽기 위한 projector 입력이고, active-room ZSET 은
 * 조회를 빠르게 하려고 두는 재생성 가능한 결과다. Redis 가 비면 Mongo 에서 다시 만든다.
 *
 * 멤버별 정렬 score는 이 projector가 방 단위로 계산해 active-room ZSET에 반영한다. 메시지 저장은
 * 작성자의 읽음 위치와 방 dirty 표시만 남기며, projector가 계산한 score와 기존 active-room 값의
 * 차이는 `score.mismatches`로 관측한다.
 */
@Service
class ChatRoomActivityProjectionService(
    private val projection: ChatRoomActivityProjectionPort,
    private val persistence: ChatRoomPersistencePort,
    private val properties: ChatRoomActivityProjectionProperties,
    private val metrics: ChatRoomActivityProjectionMetricsPort,
    private val clock: Clock,
) : ChatRoomActivityProjectionUseCase {

    private val log = LoggerFactory.getLogger(javaClass)

    override fun flush() {
        metrics.recordFlush { drainClaimedRooms() }
    }

    /**
     * claim 한 뒤 처리하지 못하고 죽은 방을 회수한다. Redis 경로가 실패했던 방이므로
     * 다시 Redis 를 믿지 않고 Mongo 기준으로 재생성한다.
     */
    override fun reclaimStalled() {
        val nowMs = clock.nowMs()
        val rooms = projection.reclaimStalledRooms(nowMs - properties.claimTimeoutMs, properties.reclaimBatchSize, nowMs)
        if (rooms.isEmpty()) {
            return
        }

        log.warn("[projection] reclaiming stalled chatroom activity. rooms={}", rooms.size)
        metrics.recordReclaimedRooms(rooms.size)
        rooms.forEach { rebuildSafely(it) }
    }

    private fun drainClaimedRooms() {
        val claims = projection.claimDirtyRooms(properties.claimBatchSize, clock.nowMs())
        metrics.recordDirtyBacklog(projection.countDirtyRooms())
        if (claims.isEmpty()) {
            return
        }

        metrics.recordClaimedRooms(claims.size)
        claims.forEach { projectClaim(it) }
    }

    private fun projectClaim(claim: ChatRoomActivityClaim) {
        try {
            val result = projection.project(claim.roomId, claim.activityMs)
            if (result.cacheMiss) {
                rebuild(claim.roomId)
                return
            }

            metrics.recordProjectedRoom(result.updatedMembers, result.mismatchedMembers)
        } catch (e: RuntimeException) {
            metrics.recordFailedRoom()
            log.warn(
                "[projection] chatroom activity projection failed. roomId={}, activityMs={}",
                claim.roomId, claim.activityMs, e,
            )
            requeueSafely(claim)
        }
    }

    private fun rebuildSafely(roomId: String) {
        try {
            rebuild(roomId)
        } catch (e: RuntimeException) {
            metrics.recordFailedRoom()
            log.warn("[projection] chatroom activity rebuild failed. roomId={}", roomId, e)
        }
    }

    private fun rebuild(roomId: String) {
        val room = persistence.findByIdWithLatestMessage(roomId).orElse(null)
        if (room == null) {
            projection.discard(roomId)
            metrics.recordDiscardedRoom()
            return
        }

        val memberActivities = persistence.listMemberReadStates(roomId).map {
            ChatRoomMemberActivity(it.memberId, it.lastMsgReadSeq, score(room, it.lastMsgReadSeq))
        }
        projection.rebuild(roomId, memberActivities)
        metrics.recordRebuiltRoom(memberActivities.size)
    }

    private fun score(room: ChatRoom, lastMsgReadSeq: Long): Long =
        if (room.hasUnread(lastMsgReadSeq)) {
            MyChatRoomScoreCalculator.unread(room.lastMsgCreatedAtMs())
        } else {
            MyChatRoomScoreCalculator.read(room.lastMsgCreatedAtMs())
        }

    private fun requeueSafely(claim: ChatRoomActivityClaim) {
        try {
            projection.requeueDirty(claim.roomId, claim.activityMs)
        } catch (e: RuntimeException) {
            // 되돌리기까지 실패하면 방은 inflight 에 남는다. claim timeout 뒤 reclaim 이 Mongo 기준으로 회수한다.
            log.warn("[projection] chatroom activity requeue failed. roomId={}", claim.roomId, e)
        }
    }
}
