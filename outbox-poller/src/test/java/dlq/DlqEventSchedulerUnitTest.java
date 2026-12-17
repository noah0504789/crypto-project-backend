package dlq;

import org.example.common.outbox.application.port.in.OutboxRelayUseCase;
import org.example.outboxpoller.dlq.DlqEventScheduler;
import org.example.outboxpoller.dlq.DlqPollerProperties;
import org.example.outboxpoller.dlq.DlqPollerState;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class DlqEventSchedulerUnitTest {

    @Test
    @DisplayName("DLQ 스위치가 꺼져 있으면 발행하지 않고, 켜면 설정한 배치 크기로 발행한다")
    void pollsOnlyWhileEnabled() {
        OutboxRelayUseCase outboxRelay = mock(OutboxRelayUseCase.class);
        DlqPollerState state = new DlqPollerState();
        DlqEventScheduler scheduler =
                new DlqEventScheduler(outboxRelay, state, new DlqPollerProperties(false, 100, 2));

        scheduler.poll();
        verifyNoInteractions(outboxRelay);

        state.start();
        scheduler.poll();
        verify(outboxRelay).publishDlq(2);
    }
}
