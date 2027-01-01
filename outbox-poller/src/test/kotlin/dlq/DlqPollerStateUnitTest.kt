package dlq

import org.assertj.core.api.Assertions.assertThat
import org.example.outboxpoller.dlq.DlqPollerProperties
import org.example.outboxpoller.dlq.DlqPollerState
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

class DlqPollerStateUnitTest {

    @Test
    @DisplayName("DLQ poller는 비활성 상태로 생성된다")
    fun constructor_shouldDisablePoller() {
        val state = DlqPollerState(DlqPollerProperties(fixedDelayMs = 10000, batchSize = 100))

        assertThat(state.isEnabled).isFalse()
    }

    @Test
    @DisplayName("start와 stop으로 DLQ poller 상태를 변경한다")
    fun startAndStop_shouldChangeState() {
        val state = DlqPollerState(DlqPollerProperties(fixedDelayMs = 10000, batchSize = 100))

        state.start()
        assertThat(state.isEnabled).isTrue()

        state.stop()
        assertThat(state.isEnabled).isFalse()
    }

    @Test
    @DisplayName("enabled 설정이 false이면 DLQ poller를 비활성화한다")
    fun init_whenDisabled_stopsPoller() {
        val state = DlqPollerState(properties(enabled = false))

        assertThat(state.isEnabled).isFalse()
    }

    @Test
    @DisplayName("enabled 설정이 true이면 DLQ poller를 활성화한다")
    fun init_whenEnabled_startsPoller() {
        val state = DlqPollerState(properties(enabled = true))

        assertThat(state.isEnabled).isTrue()
    }

    private fun properties(enabled: Boolean): DlqPollerProperties {
        return DlqPollerProperties(enabled = enabled, fixedDelayMs = 10000, batchSize = 100)
    }
}
