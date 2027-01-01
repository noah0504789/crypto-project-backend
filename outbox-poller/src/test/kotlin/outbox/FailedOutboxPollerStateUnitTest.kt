package outbox

import org.assertj.core.api.Assertions.assertThat
import org.example.outboxpoller.outbox.failed.FailedOutboxPollerProperties
import org.example.outboxpoller.outbox.failed.FailedOutboxPollerState
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

class FailedOutboxPollerStateUnitTest {

    @Test
    @DisplayName("FAILED 복구 폴러의 초기 상태는 설정을 따른다")
    fun init_appliesConfiguredState() {
        assertThat(FailedOutboxPollerState(properties(enabled = true)).isEnabled).isTrue()
        assertThat(FailedOutboxPollerState(properties(enabled = false)).isEnabled).isFalse()
    }

    private fun properties(enabled: Boolean): FailedOutboxPollerProperties {
        return FailedOutboxPollerProperties(enabled = enabled, fixedDelayMs = 10000, batchSize = 100)
    }
}
