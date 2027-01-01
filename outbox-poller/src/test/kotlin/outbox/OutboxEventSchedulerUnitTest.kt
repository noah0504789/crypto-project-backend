package outbox

import java.time.Duration
import org.example.common.outbox.application.port.`in`.OutboxRelayUseCase
import org.example.common.outbox.domain.OutboxDispatchType
import org.example.outboxpoller.outbox.OutboxEventScheduler
import org.example.outboxpoller.outbox.OutboxPollerProperties
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.ArgumentMatchers.eq
import org.mockito.Mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.junit.jupiter.MockitoExtension

@ExtendWith(MockitoExtension::class)
class OutboxEventSchedulerUnitTest {

    @Mock
    private lateinit var outboxPollerService: OutboxRelayUseCase

    private lateinit var sut: OutboxEventScheduler

    @BeforeEach
    fun setUp() {
        val outboxPollerProperties = properties(generalEnabled = true, broadcastEnabled = true)

        sut = OutboxEventScheduler(outboxPollerService, outboxPollerProperties)
    }

    @Test
    @DisplayName("general poller가 enabled이면 GENERAL 타입 pending outbox 발행을 요청한다")
    fun pollGeneral_whenEnabled_publishesGeneralPendingOutbox() {
        // given
        sut = OutboxEventScheduler(outboxPollerService, properties(generalEnabled = true, broadcastEnabled = false))

        // when
        sut.pollGeneral()

        // then
        verify(outboxPollerService).publishPending(OutboxDispatchType.GENERAL, 100, 3, Duration.ofSeconds(30))
        verify(outboxPollerService, never()).publishPending(eq(OutboxDispatchType.BROADCAST), anyInt(), anyInt(), any())
    }

    @Test
    @DisplayName("general poller가 disabled이면 아무 작업도 하지 않는다")
    fun pollGeneral_whenDisabled_doesNothing() {
        // given
        sut = OutboxEventScheduler(outboxPollerService, properties(generalEnabled = false, broadcastEnabled = true))

        // when
        sut.pollGeneral()

        // then
        verify(outboxPollerService, never()).publishPending(any(), anyInt(), anyInt(), any())
    }

    @Test
    @DisplayName("broadcast poller가 enabled이면 BROADCAST 타입 pending outbox 발행을 요청한다")
    fun pollBroadcast_whenEnabled_publishesBroadcastPendingOutbox() {
        // given
        sut = OutboxEventScheduler(outboxPollerService, properties(generalEnabled = false, broadcastEnabled = true))

        // when
        sut.pollBroadcast()

        // then
        verify(outboxPollerService).publishPending(OutboxDispatchType.BROADCAST, 100, 3, Duration.ofSeconds(30))
        verify(outboxPollerService, never()).publishPending(eq(OutboxDispatchType.GENERAL), anyInt(), anyInt(), any())
    }

    @Test
    @DisplayName("broadcast poller가 disabled이면 아무 작업도 하지 않는다")
    fun pollBroadcast_whenDisabled_doesNothing() {
        // given
        sut = OutboxEventScheduler(outboxPollerService, properties(generalEnabled = true, broadcastEnabled = false))

        // when
        sut.pollBroadcast()

        // then
        verify(outboxPollerService, never()).publishPending(any(), anyInt(), anyInt(), any())
    }

    private fun properties(generalEnabled: Boolean, broadcastEnabled: Boolean): OutboxPollerProperties {
        return OutboxPollerProperties(
            general = OutboxPollerProperties.Item(
                enabled = generalEnabled,
                fixedDelayMs = 1000,
                batchSize = 100,
                maxRetryCnt = 3,
                retryDelayMs = 30_000L,
            ),
            broadcast = OutboxPollerProperties.Item(
                enabled = broadcastEnabled,
                fixedDelayMs = 1000,
                batchSize = 100,
                maxRetryCnt = 3,
                retryDelayMs = 30_000L,
            )
        )
    }
}
