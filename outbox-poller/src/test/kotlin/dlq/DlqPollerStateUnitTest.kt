package dlq

import org.assertj.core.api.Assertions.assertThat
import org.example.outboxpoller.dlq.DlqPollerState
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

class DlqPollerStateUnitTest {

    @Test
    @DisplayName("DLQ poller는 비활성 상태로 생성된다")
    fun constructor_shouldDisablePoller() {
        val state = DlqPollerState()

        assertThat(state.isEnabled()).isFalse()
    }

    @Test
    @DisplayName("start와 stop으로 DLQ poller 상태를 변경한다")
    fun startAndStop_shouldChangeState() {
        val state = DlqPollerState()

        state.start()
        assertThat(state.isEnabled()).isTrue()

        state.stop()
        assertThat(state.isEnabled()).isFalse()
    }
}
