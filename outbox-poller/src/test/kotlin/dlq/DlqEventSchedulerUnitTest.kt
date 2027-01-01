package dlq

import org.example.common.outbox.application.port.`in`.OutboxRelayUseCase
import org.example.outboxpoller.dlq.DlqEventScheduler
import org.example.outboxpoller.dlq.DlqPollerProperties
import org.example.outboxpoller.dlq.DlqPollerState
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions

class DlqEventSchedulerUnitTest {

    @Test
    @DisplayName("DLQ 스위치가 꺼져 있으면 발행하지 않고, 켜면 설정한 배치 크기로 발행한다")
    fun pollsOnlyWhileEnabled() {
        val outboxRelay = mock(OutboxRelayUseCase::class.java)
        val properties = DlqPollerProperties(enabled = false, fixedDelayMs = 100, batchSize = 2)
        val state = DlqPollerState(properties)
        val scheduler = DlqEventScheduler(outboxRelay, state, properties)

        scheduler.poll()
        verifyNoInteractions(outboxRelay)

        state.start()
        scheduler.poll()
        verify(outboxRelay).publishDlq(2)
    }
}
