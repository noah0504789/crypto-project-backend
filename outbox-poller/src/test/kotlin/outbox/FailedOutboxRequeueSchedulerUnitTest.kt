package outbox

import org.assertj.core.api.Assertions.assertThat
import org.example.common.outbox.application.port.`in`.OutboxRelayUseCase
import org.example.outboxpoller.outbox.failed.FailedOutboxPollerProperties
import org.example.outboxpoller.outbox.failed.FailedOutboxPollerState
import org.example.outboxpoller.outbox.failed.FailedOutboxPollerStateInitializer
import org.example.outboxpoller.outbox.failed.FailedOutboxRequeueScheduler
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mockito.`when`
import org.mockito.Mockito.mock
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.verifyNoMoreInteractions
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension

@ExtendWith(OutputCaptureExtension::class)
class FailedOutboxRequeueSchedulerUnitTest {

    @Test
    @DisplayName("FAILED 복구 폴러는 활성 상태에서만 설정한 배치 크기로 재등록한다")
    fun poll_requeuesOnlyWhileEnabled(output: CapturedOutput) {
        val outboxService = mock(OutboxRelayUseCase::class.java)
        val state = FailedOutboxPollerState()
        val scheduler = FailedOutboxRequeueScheduler(outboxService, state, properties(false))

        scheduler.poll()
        verifyNoInteractions(outboxService)

        `when`(outboxService.requeueFailed(100)).thenReturn(3, 0)
        state.start()
        scheduler.poll()
        scheduler.poll()
        verify(outboxService, times(2)).requeueFailed(100)
        assertThat(output.out).contains("[outbox-failed] requeued count=3")
        assertThat(output.out).doesNotContain("[outbox-failed] requeued count=0")

        state.stop()
        scheduler.poll()
        verifyNoMoreInteractions(outboxService)
    }

    @Test
    @DisplayName("FAILED 복구 폴러의 초기 상태는 설정을 따른다")
    fun init_appliesConfiguredState() {
        val state = FailedOutboxPollerState()

        FailedOutboxPollerStateInitializer(state, properties(true)).init()
        assertThat(state.isEnabled()).isTrue()

        FailedOutboxPollerStateInitializer(state, properties(false)).init()
        assertThat(state.isEnabled()).isFalse()
    }

    private fun properties(enabled: Boolean): FailedOutboxPollerProperties {
        return FailedOutboxPollerProperties(enabled, 10000, 100)
    }
}
