package org.example.chat.chatroom.adapter.out.metrics

import io.micrometer.core.instrument.Counter
import io.micrometer.core.instrument.DistributionSummary
import io.micrometer.core.instrument.Gauge
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.Timer
import org.example.chat.chatroom.application.enums.ChatRoomActivityProjectionMetricNames
import org.example.chat.chatroom.application.port.out.ChatRoomActivityProjectionMetricsPort
import org.springframework.stereotype.Component
import java.util.concurrent.atomic.AtomicLong

/**
 * 방 activity projector 계측. 태그는 고정된 저카디널리티 값만 쓰고 `roomId`·`memberId` 는
 * 태그로 넣지 않는다.
 *
 * `score.mismatches` 는 projection 반영 전의 active-room score와 projector 계산이
 * 다른 멤버 수다. score가 실제로 변한 정상 갱신도 포함하므로 0이 목표값은 아니며, 변화량의
 * 추이를 보는 지표다.
 */
@Component
class MicrometerChatRoomActivityProjectionMetricsAdapter(
    private val registry: MeterRegistry,
) : ChatRoomActivityProjectionMetricsPort {

    private val flushTimer = Timer.builder(ChatRoomActivityProjectionMetricNames.FLUSH_DURATION)
        .description("Duration of one chat room activity projection flush cycle")
        .register(registry)
    private val claimedRoomCounter = roomCounter("claimed")
    private val projectedRoomCounter = roomCounter("projected")
    private val rebuiltRoomCounter = roomCounter("rebuilt")
    private val reclaimedRoomCounter = roomCounter("reclaimed")
    private val discardedRoomCounter = roomCounter("discarded")
    private val failedRoomCounter = roomCounter("failed")
    private val projectedMemberSummary = memberSummary("projection")
    private val rebuiltMemberSummary = memberSummary("rebuild")
    private val scoreMismatchCounter = Counter.builder(ChatRoomActivityProjectionMetricNames.SCORE_MISMATCHES)
        .description("Members whose projected sort score differs from the previous active-room value")
        .register(registry)
    private val dirtyBacklog = AtomicLong()

    init {
        Gauge.builder(ChatRoomActivityProjectionMetricNames.DIRTY_BACKLOG, dirtyBacklog) { it.get().toDouble() }
            .description("Rooms waiting in the activity projection dirty index")
            .register(registry)
    }

    override fun recordFlush(action: Runnable) {
        flushTimer.record(action)
    }

    override fun recordClaimedRooms(rooms: Int) {
        claimedRoomCounter.increment(rooms.toDouble())
    }

    override fun recordProjectedRoom(updatedMembers: Int, mismatchedMembers: Int) {
        projectedRoomCounter.increment()
        projectedMemberSummary.record(updatedMembers.toDouble())
        scoreMismatchCounter.increment(mismatchedMembers.toDouble())
    }

    override fun recordRebuiltRoom(members: Int) {
        rebuiltRoomCounter.increment()
        rebuiltMemberSummary.record(members.toDouble())
    }

    override fun recordReclaimedRooms(rooms: Int) {
        reclaimedRoomCounter.increment(rooms.toDouble())
    }

    override fun recordDiscardedRoom() {
        discardedRoomCounter.increment()
    }

    override fun recordFailedRoom() {
        failedRoomCounter.increment()
    }

    override fun recordDirtyBacklog(dirtyRooms: Long) {
        dirtyBacklog.set(dirtyRooms)
    }

    private fun roomCounter(result: String): Counter =
        Counter.builder(ChatRoomActivityProjectionMetricNames.ROOMS)
            .description("Chat rooms handled by the activity projector")
            .tag("result", result)
            .register(registry)

    private fun memberSummary(source: String): DistributionSummary =
        DistributionSummary.builder(ChatRoomActivityProjectionMetricNames.MEMBERS)
            .description("Members updated per room by the activity projector")
            .baseUnit("members")
            .tag("source", source)
            .register(registry)
}
