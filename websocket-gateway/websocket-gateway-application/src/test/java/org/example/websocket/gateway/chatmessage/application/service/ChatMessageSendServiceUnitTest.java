package org.example.websocket.gateway.chatmessage.application.service;

import org.example.websocket.gateway.chatmessage.application.exception.ChatMessageCommandException;
import org.example.websocket.gateway.chatmessage.application.exception.ChatMessageCommandFailureCode;
import org.example.websocket.gateway.chatmessage.application.port.out.ChatMessageAckPort;
import org.example.websocket.gateway.chatmessage.application.port.out.ChatMessageCommandPort;
import org.example.websocket.gateway.chatmessage.application.port.out.ChatMessageMetricsPort;
import org.example.websocket.gateway.chatmessage.application.port.out.MessageIdGeneratePort;
import org.example.websocket.gateway.chatmessage.application.service.command.ChatMessageHardDeleteCommand;
import org.example.websocket.gateway.chatmessage.application.service.command.ChatMessageSaveCommand;
import org.example.websocket.gateway.chatmessage.application.service.command.ChatMessageSendCommand;
import org.example.websocket.gateway.chatmessage.application.service.result.ChatMessageAckResult;
import org.example.websocket.gateway.chatmessage.application.service.result.ChatMessageHardDeleteResult;
import org.example.websocket.gateway.chatmessage.application.service.result.ChatMessageSendResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ChatMessageSendServiceUnitTest {

    @Mock
    private ChatMessageCommandPort chatMessageCommandPort;

    @Mock
    private ChatMessageAckPort chatMessageAckPort;

    private final MessageIdGeneratePort messageIdGeneratePort = () -> "body-id";

    @Mock
    private ChatMessageMetricsPort chatMessageMetricsPort;

    private ChatMessageSendService sut;

    @BeforeEach
    void setUp() {
        sut = new ChatMessageSendService(
                chatMessageCommandPort,
                messageIdGeneratePort,
                chatMessageAckPort,
                chatMessageMetricsPort,
                Runnable::run
        );
    }

    @Test
    @DisplayName("save 성공 시 writer에게 성공 ACK를 전송한다")
    void send_shouldSendSuccessAck_whenSaveSucceeded() {
        ChatMessageSendCommand command = command();

        ChatMessageSendResult result = new ChatMessageSendResult(
                true,
                "body-id",
                12345L
        );

        when(chatMessageCommandPort.save(saveCommand()))
                .thenReturn(CompletableFuture.completedFuture(result));

        sut.send(command);

        ArgumentCaptor<ChatMessageAckResult> ackCaptor =
                ArgumentCaptor.forClass(ChatMessageAckResult.class);

        verify(chatMessageAckPort).success(eq("writer-id"), ackCaptor.capture());

        ChatMessageAckResult ack = ackCaptor.getValue();

        assertThat(ack.messageId()).isEqualTo("body-id");
        assertThat(ack.clientMessageId()).isEqualTo("client-body-id");
        assertThat(ack.success()).isTrue();
        assertThat(ack.timestamp()).isEqualTo(12345L);

        verify(chatMessageAckPort, never()).failure(any(), any(), any());
        verify(chatMessageMetricsPort, never()).recordSaveFailure(any());
        verify(chatMessageCommandPort, never()).hardDelete(any());
    }

    @Test
    @DisplayName("save 중 DEADLINE_EXCEEDED 발생 시 save metric 기록, hardDelete 실행, 실패 ACK를 전송한다")
    void send_shouldRecordMetricHardDeleteAndSendFailureAck_whenSaveDeadlineExceeded() {
        ChatMessageSendCommand command = command();

        when(chatMessageCommandPort.save(saveCommand()))
                .thenReturn(failedFuture(commandException(ChatMessageCommandFailureCode.DEADLINE_EXCEEDED)));

        when(chatMessageCommandPort.hardDelete(any()))
                .thenReturn(CompletableFuture.completedFuture(hardDeleteResult()));

        sut.send(command);

        verify(chatMessageMetricsPort).recordSaveFailure(ChatMessageCommandFailureCode.DEADLINE_EXCEEDED);

        ArgumentCaptor<ChatMessageHardDeleteCommand> hardDeleteCaptor =
                ArgumentCaptor.forClass(ChatMessageHardDeleteCommand.class);

        verify(chatMessageCommandPort).hardDelete(hardDeleteCaptor.capture());

        ChatMessageHardDeleteCommand hardDeleteCommand = hardDeleteCaptor.getValue();

        assertThat(hardDeleteCommand.messageId()).isEqualTo("body-id");
        assertThat(hardDeleteCommand.roomId()).isEqualTo("room-id");

        verify(chatMessageAckPort).failure(
                "writer-id",
                "client-body-id",
                ChatMessageCommandFailureCode.DEADLINE_EXCEEDED.name()
        );

        verify(chatMessageAckPort, never()).success(any(), any());
    }

    @ParameterizedTest
    @EnumSource(value = ChatMessageCommandFailureCode.class, mode = EnumSource.Mode.EXCLUDE, names = {"DEADLINE_EXCEEDED", "UNKNOWN"})
    @DisplayName("시간 초과 외의 알려진 저장 실패는 해당 코드로 기록하고 보상 없이 실패 ACK를 보낸다")
    void send_shouldRecordCodeAndSendFailureAck_withoutCompensation(ChatMessageCommandFailureCode code) {
        ChatMessageSendCommand command = command();

        when(chatMessageCommandPort.save(saveCommand()))
                .thenReturn(failedFuture(commandException(code)));

        sut.send(command);

        verify(chatMessageMetricsPort).recordSaveFailure(code);

        verify(chatMessageCommandPort, never()).hardDelete(any());

        verify(chatMessageAckPort).failure(
                "writer-id",
                "client-body-id",
                code.name()
        );

        verify(chatMessageAckPort, never()).success(any(), any());
    }

    @Test
    @DisplayName("save 중 UNKNOWN 발생 시 metric과 hardDelete 없이 실패 ACK를 전송한다")
    void send_shouldOnlySendFailureAck_whenSaveUnknownFailed() {
        ChatMessageSendCommand command = command();

        when(chatMessageCommandPort.save(saveCommand()))
                .thenReturn(failedFuture(commandException(ChatMessageCommandFailureCode.UNKNOWN)));

        sut.send(command);

        verify(chatMessageMetricsPort, never()).recordSaveFailure(any());
        verify(chatMessageCommandPort, never()).hardDelete(any());

        verify(chatMessageAckPort).failure(
                "writer-id",
                "client-body-id",
                ChatMessageCommandFailureCode.UNKNOWN.name()
        );

        verify(chatMessageAckPort, never()).success(any(), any());
    }

    @ParameterizedTest
    @EnumSource(value = ChatMessageCommandFailureCode.class, names = {"CANCELLED", "INTERNAL", "INVALID_ARGUMENT"})
    @DisplayName("재시도 대상이 아닌 보상 삭제 실패는 한 번만 호출하고 기록하며, ACK는 원래 저장 시간 초과를 알린다")
    void send_shouldRecordHardDeleteFailure_withoutReplacingSaveFailure(ChatMessageCommandFailureCode deleteFailure) {
        ChatMessageSendCommand command = command();

        when(chatMessageCommandPort.save(saveCommand()))
                .thenReturn(failedFuture(commandException(ChatMessageCommandFailureCode.DEADLINE_EXCEEDED)));

        when(chatMessageCommandPort.hardDelete(any()))
                .thenReturn(failedFuture(commandException(deleteFailure)));

        sut.send(command);

        verify(chatMessageMetricsPort).recordSaveFailure(ChatMessageCommandFailureCode.DEADLINE_EXCEEDED);
        verify(chatMessageMetricsPort).recordHardDeleteFailure(deleteFailure);
        verify(chatMessageCommandPort, times(1)).hardDelete(any());

        verify(chatMessageAckPort).failure(
                "writer-id",
                "client-body-id",
                ChatMessageCommandFailureCode.DEADLINE_EXCEEDED.name()
        );
    }

    @Test
    @DisplayName("보상 삭제가 일시적으로 실패하면 같은 messageId·roomId 로 다시 보내고, 성공하면 실패를 기록하지 않는다. 실패 ACK 는 재시도를 기다리지 않는다")
    void send_shouldRetryHardDelete_whenTemporaryFailureThenSuccess() {
        ChatMessageSendCommand command = command();
        when(chatMessageCommandPort.save(saveCommand()))
                .thenReturn(failedFuture(commandException(ChatMessageCommandFailureCode.DEADLINE_EXCEEDED)));
        when(chatMessageCommandPort.hardDelete(any()))
                .thenReturn(failedFuture(commandException(ChatMessageCommandFailureCode.UNAVAILABLE)))
                .thenReturn(CompletableFuture.completedFuture(hardDeleteResult()));

        sut.send(command);

        verify(chatMessageAckPort).failure("writer-id", "client-body-id", ChatMessageCommandFailureCode.DEADLINE_EXCEEDED.name());
        ArgumentCaptor<ChatMessageHardDeleteCommand> captor = ArgumentCaptor.forClass(ChatMessageHardDeleteCommand.class);
        verify(chatMessageCommandPort, timeout(2_000).times(2)).hardDelete(captor.capture());
        assertThat(captor.getAllValues()).extracting(ChatMessageHardDeleteCommand::messageId).containsOnly("body-id");
        assertThat(captor.getAllValues()).extracting(ChatMessageHardDeleteCommand::roomId).containsOnly("room-id");
        verify(chatMessageMetricsPort, after(300).never()).recordHardDeleteFailure(any());
    }

    @Test
    @DisplayName("보상 삭제가 계속 일시적으로 실패하면 최대 3번까지만 시도하고 최종 실패를 한 번 기록한다")
    void send_shouldStopHardDeleteRetry_whenAttemptsExhausted() {
        ChatMessageSendCommand command = command();
        when(chatMessageCommandPort.save(saveCommand()))
                .thenReturn(failedFuture(commandException(ChatMessageCommandFailureCode.DEADLINE_EXCEEDED)));
        when(chatMessageCommandPort.hardDelete(any()))
                .thenReturn(failedFuture(commandException(ChatMessageCommandFailureCode.UNAVAILABLE)));

        sut.send(command);

        verify(chatMessageMetricsPort, timeout(3_000)).recordHardDeleteFailure(ChatMessageCommandFailureCode.UNAVAILABLE);
        verify(chatMessageCommandPort, times(3)).hardDelete(any());
        verify(chatMessageCommandPort, after(800).times(3)).hardDelete(any());
    }

    @Test
    @DisplayName("성공 ACK 전송이 실패해도 저장 실패로 처리하지 않는다")
    void send_shouldNotTreatAsSaveFailure_whenSuccessAckFailed() {
        ChatMessageSendCommand command = command();

        when(chatMessageCommandPort.save(saveCommand()))
                .thenReturn(CompletableFuture.completedFuture(new ChatMessageSendResult(true, "body-id", 12345L)));

        doThrow(new RuntimeException("ack send failed"))
                .when(chatMessageAckPort).success(any(), any());

        sut.send(command);

        verify(chatMessageAckPort, never()).failure(any(), any(), any());
        verify(chatMessageMetricsPort, never()).recordSaveFailure(any());
        verify(chatMessageCommandPort, never()).hardDelete(any());
    }

    @Test
    @DisplayName("실패 ACK 전송까지 실패해도 send 호출자에게 예외를 전파하지 않는다")
    void send_shouldNotPropagateException_whenFailureAckAlsoFailed() {
        ChatMessageSendCommand command = command();

        when(chatMessageCommandPort.save(saveCommand()))
                .thenReturn(failedFuture(commandException(ChatMessageCommandFailureCode.CANCELLED)));

        doThrow(new RuntimeException("ack send failed"))
                .when(chatMessageAckPort).failure(any(), any(), any());

        assertThatCode(() -> sut.send(command)).doesNotThrowAnyException();

        verify(chatMessageMetricsPort).recordSaveFailure(ChatMessageCommandFailureCode.CANCELLED);
    }

    private ChatMessageSendCommand command() {
        return new ChatMessageSendCommand(
                "client-body-id",
                "room-id",
                "writer-id",
                "hello"
        );
    }

    private ChatMessageSaveCommand saveCommand() {
        return ChatMessageSaveCommand.of(command(), "body-id");
    }

    private ChatMessageHardDeleteResult hardDeleteResult() {
        return new ChatMessageHardDeleteResult(
                true,
                "body-id",
                true,
                false,
                false
        );
    }

    private ChatMessageCommandException commandException(ChatMessageCommandFailureCode code) {
        return new ChatMessageCommandException(
                code,
                new RuntimeException(code.name())
        );
    }

    private <T> CompletableFuture<T> failedFuture(Throwable error) {
        CompletableFuture<T> future = new CompletableFuture<>();
        future.completeExceptionally(error);
        return future;
    }
}
