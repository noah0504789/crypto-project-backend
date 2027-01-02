package org.example.chat

import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import org.assertj.core.api.Assertions.assertThat
import org.example.chat.chatroom.adapter.out.metrics.MicrometerChatRoomActivityProjectionMetricsAdapter
import org.example.chat.chatroom.adapter.out.scheduler.ChatRoomActivityProjectionScheduler
import org.example.chat.chatroom.adapter.out.scheduler.ChatRoomCleanupScheduler
import org.example.chat.chatroom.adapter.out.scheduler.ChatRoomPopularityScheduler
import org.example.chat.chatroom.application.port.`in`.ChatRoomActivityProjectionUseCase
import org.example.chat.chatroom.application.port.`in`.ChatRoomCleanupUseCase
import org.example.chat.chatroom.application.port.`in`.PopularChatRoomRefreshUseCase
import org.example.chat.chatroom.application.properties.ChatRoomCleanupProperties
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.springframework.scheduling.annotation.Scheduled

class ChatSchedulerAndMetricsUnitTest {

    @Test
    @DisplayName("스케줄러는 유스케이스만 부른다")
    fun delegates() {
        val projection = mock(ChatRoomActivityProjectionUseCase::class.java)
        val cleanup = mock(ChatRoomCleanupUseCase::class.java)
        val refresh = mock(PopularChatRoomRefreshUseCase::class.java)

        ChatRoomActivityProjectionScheduler(projection).run {
            flush()
            reclaimStalled()
        }
        ChatRoomCleanupScheduler(cleanup, ChatRoomCleanupProperties(100)).cleanupClosedRooms()
        ChatRoomPopularityScheduler(refresh).refreshPopularRooms()

        verify(projection).flush()
        verify(projection).reclaimStalled()
        verify(cleanup).cleanupClosedRooms(100)
        verify(refresh).refresh()
    }

    @Test
    @DisplayName("실행 주기 설정 키를 유지한다")
    fun keepsScheduleKeys() {
        fun schedule(type: Class<*>, method: String) =
            type.getMethod(method).getAnnotation(Scheduled::class.java).run { cron + fixedDelayString }

        val projection = ChatRoomActivityProjectionScheduler::class.java
        assertThat(schedule(projection, "flush")).isEqualTo("\${chat.scheduler.room-activity-projection.flush-delay-ms}")
        assertThat(schedule(projection, "reclaimStalled"))
            .isEqualTo("\${chat.scheduler.room-activity-projection.reclaim-delay-ms}")
        assertThat(schedule(ChatRoomCleanupScheduler::class.java, "cleanupClosedRooms"))
            .isEqualTo("\${chat.scheduler.room-cleanup.cron}")
        assertThat(schedule(ChatRoomPopularityScheduler::class.java, "refreshPopularRooms"))
            .isEqualTo("\${chat.scheduler.popularity-refresh.cron}")
    }

    @Test
    @DisplayName("방 활동 반영 지표의 이름과 태그를 유지한다")
    fun recordsProjectionMetrics() {
        val registry = SimpleMeterRegistry()
        val sut = MicrometerChatRoomActivityProjectionMetricsAdapter(registry)

        sut.recordFlush { }
        sut.recordClaimedRooms(2)
        sut.recordProjectedRoom(5, 3)
        sut.recordRebuiltRoom(4)
        sut.recordReclaimedRooms(6)
        sut.recordDiscardedRoom()
        sut.recordFailedRoom()
        sut.recordDirtyBacklog(9)

        fun rooms(result: String) = registry.get("$PREFIX.rooms").tag("result", result).counter().count()
        assertThat(registry.get("$PREFIX.flush").timer().count()).isEqualTo(1)
        assertThat(listOf("claimed", "projected", "rebuilt", "reclaimed", "discarded", "failed").map { rooms(it) })
            .containsExactly(2.0, 1.0, 1.0, 6.0, 1.0, 1.0)
        assertThat(registry.get("$PREFIX.members").tag("source", "projection").summary().totalAmount()).isEqualTo(5.0)
        assertThat(registry.get("$PREFIX.members").tag("source", "rebuild").summary().totalAmount()).isEqualTo(4.0)
        assertThat(registry.get("$PREFIX.score.mismatches").counter().count()).isEqualTo(3.0)
        assertThat(registry.get("$PREFIX.dirty.backlog").gauge().value()).isEqualTo(9.0)
    }

    private companion object {
        const val PREFIX = "chat.room.activity.projection"
    }
}
