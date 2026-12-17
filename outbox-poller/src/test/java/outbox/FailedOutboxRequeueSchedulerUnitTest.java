package outbox;

import org.example.common.outbox.application.port.in.OutboxRelayUseCase;
import org.example.outboxpoller.outbox.failed.FailedOutboxPollerProperties;
import org.example.outboxpoller.outbox.failed.FailedOutboxPollerState;
import org.example.outboxpoller.outbox.failed.FailedOutboxPollerStateInitializer;
import org.example.outboxpoller.outbox.failed.FailedOutboxRequeueScheduler;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(OutputCaptureExtension.class)
class FailedOutboxRequeueSchedulerUnitTest {

    @Test
    @DisplayName("FAILED 복구 폴러는 활성 상태에서만 설정한 배치 크기로 재등록한다")
    void poll_requeuesOnlyWhileEnabled(CapturedOutput output) {
        OutboxRelayUseCase outboxService = mock(OutboxRelayUseCase.class);
        FailedOutboxPollerState state = new FailedOutboxPollerState();
        FailedOutboxRequeueScheduler scheduler =
                new FailedOutboxRequeueScheduler(outboxService, state, properties(false));

        scheduler.poll();
        verifyNoInteractions(outboxService);

        when(outboxService.requeueFailed(100)).thenReturn(3, 0);
        state.start();
        scheduler.poll();
        scheduler.poll();
        verify(outboxService, times(2)).requeueFailed(100);
        assertThat(output.getOut()).contains("[outbox-failed] requeued count=3");
        assertThat(output.getOut()).doesNotContain("[outbox-failed] requeued count=0");

        state.stop();
        scheduler.poll();
        verifyNoMoreInteractions(outboxService);
    }

    @Test
    @DisplayName("FAILED 복구 폴러의 초기 상태는 설정을 따른다")
    void init_appliesConfiguredState() {
        FailedOutboxPollerState state = new FailedOutboxPollerState();

        new FailedOutboxPollerStateInitializer(state, properties(true)).init();
        assertThat(state.isEnabled()).isTrue();

        new FailedOutboxPollerStateInitializer(state, properties(false)).init();
        assertThat(state.isEnabled()).isFalse();
    }

    private FailedOutboxPollerProperties properties(boolean enabled) {
        return new FailedOutboxPollerProperties(enabled, 10000, 100);
    }
}
