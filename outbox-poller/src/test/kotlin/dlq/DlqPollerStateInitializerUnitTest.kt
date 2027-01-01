package dlq

import org.assertj.core.api.Assertions.assertThat
import org.example.outboxpoller.dlq.DlqPollerProperties
import org.example.outboxpoller.dlq.DlqPollerState
import org.example.outboxpoller.dlq.DlqPollerStateInitializer
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

class DlqPollerStateInitializerUnitTest {

    @Test
    @DisplayName("enabled 설정이 false이면 DLQ poller를 비활성화한다")
    fun init_whenDisabled_stopsPoller() {
        val state = DlqPollerState()
        state.start()
        val initializer = DlqPollerStateInitializer(
                state,
                properties(false)
        )

        initializer.init()

        assertThat(state.isEnabled()).isFalse()
    }

    @Test
    @DisplayName("enabled 설정이 true이면 DLQ poller를 활성화한다")
    fun init_whenEnabled_startsPoller() {
        val state = DlqPollerState()
        val initializer = DlqPollerStateInitializer(
                state,
                properties(true)
        )

        initializer.init()

        assertThat(state.isEnabled()).isTrue()
    }

    private fun properties(enabled: Boolean): DlqPollerProperties {
        return DlqPollerProperties(enabled, 10000, 100)
    }
}
