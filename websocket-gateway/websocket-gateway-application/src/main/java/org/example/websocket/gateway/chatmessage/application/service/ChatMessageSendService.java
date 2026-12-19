package org.example.websocket.gateway.chatmessage.application.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.websocket.gateway.chatmessage.application.exception.ChatMessageCommandException;
import org.example.websocket.gateway.chatmessage.application.exception.ChatMessageCommandFailureCode;
import org.example.websocket.gateway.chatmessage.application.port.in.ChatMessageSendUseCase;
import org.example.websocket.gateway.chatmessage.application.port.out.ChatMessageAckPort;
import org.example.websocket.gateway.chatmessage.application.port.out.ChatMessageCommandPort;
import org.example.websocket.gateway.chatmessage.application.port.out.ChatMessageMetricsPort;
import org.example.websocket.gateway.chatmessage.application.port.out.MessageIdGeneratePort;
import org.example.websocket.gateway.chatmessage.application.service.command.ChatMessageHardDeleteCommand;
import org.example.websocket.gateway.chatmessage.application.service.command.ChatMessageSaveCommand;
import org.example.websocket.gateway.chatmessage.application.service.command.ChatMessageSendCommand;
import org.example.websocket.gateway.chatmessage.application.service.result.ChatMessageAckResult;
import org.example.websocket.gateway.chatmessage.application.service.result.ChatMessageSendResult;
import org.springframework.stereotype.Service;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
@RequiredArgsConstructor
public class ChatMessageSendService implements ChatMessageSendUseCase {

    private final ChatMessageCommandPort chatMessageCommandPort;
    private final MessageIdGeneratePort messageIdGeneratePort;
    private final ChatMessageAckPort chatMessageAckPort;
    private final ChatMessageMetricsPort chatMessageMetricsPort;
    private final Executor chatMessageAckExecutor;

    private static final int HARD_DELETE_MAX_ATTEMPTS = 3;
    private static final long HARD_DELETE_INITIAL_BACKOFF_MS = 200L;

    // 콜백 실행 스레드를 명시한다. 생략하면 gRPC 응답 스레드(상한 없는 캐시 풀)에서 돈다.
    // 성공·실패를 한 분기에서 받는다. thenAccept 뒤에 exceptionally 를 붙이면 성공 ACK 전송 실패가
    // 저장 실패로 섞여, 저장에 성공한 메시지에 실패 ACK 가 나간다(클라이언트 재전송 유발).
    @Override
    public void send(ChatMessageSendCommand command) {
        ChatMessageSaveCommand saveCommand = ChatMessageSaveCommand.of(command, messageIdGeneratePort.generate());

        chatMessageCommandPort.save(saveCommand)
                .whenCompleteAsync((result, error) -> {
                    try {
                        if (error != null) {
                            handleSaveError(saveCommand, error);
                        } else {
                            sendSuccessAck(saveCommand, result);
                        }
                    } catch (Exception callbackError) {
                        logSendFailure(saveCommand, callbackError);
                    } catch (Error fatalError) {
                        // 이 서비스가 처리할 수 있는 실패가 아니다. 버려지는 future 에 담겨
                        // 흔적이 사라지므로 남기기만 하고 다시 던진다.
                        logSendFailure(saveCommand, fatalError);
                        throw fatalError;
                    }
                }, chatMessageAckExecutor);
    }

    // send 는 fire-and-forget 이라 반환 future 를 아무도 받지 않는다. 콜백이 던진 예외를
    // CompletableFuture 가 그 future 에 담아 버리고 끝나므로, 직접 잡아 남긴다.
    private void logSendFailure(ChatMessageSaveCommand command, Throwable error) {
        log.error(
                "[stomp] chat message send callback failed. messageId={}, roomId={}",
                command.messageId(),
                command.roomId(),
                error
        );
    }

    private void sendSuccessAck(ChatMessageSaveCommand command, ChatMessageSendResult result) {
        chatMessageAckPort.success(
                command.writerId(),
                ChatMessageAckResult.from(command, result)
        );
    }

    private void handleSaveError(ChatMessageSaveCommand command, Throwable error) {
        ChatMessageCommandFailureCode code = ChatMessageCommandException.resolveCode(error);

        if (code.isRecordable()) {
            chatMessageMetricsPort.recordSaveFailure(code);
        }

        if (shouldHardDelete(code)) {
            hardDelete(command);
        }

        chatMessageAckPort.failure(
                command.writerId(),
                command.clientMessageId(),
                code.name()
        );
    }

    private boolean shouldHardDelete(ChatMessageCommandFailureCode code) {
        return code == ChatMessageCommandFailureCode.DEADLINE_EXCEEDED;
    }

    // 저장 응답이 끊겨도 chat 이 삭제 표식을 남기면 뒤늦은 저장이 막힌다. 표식이 남지 않는 건 삭제 요청이 도달하지 못했을 때뿐이라,
    // 일시적인 실패만 같은 messageId·roomId 로 간격을 두고 다시 보낸다. chat 도 안에서 재시도하므로 총 시도를 작게 묶는다.
    // 삭제는 같은 ID 에서 멱등이라(chat 이 이미 표식이면 집계를 바꾸지 않는다) 응답만 유실돼 다시 보내도 안전하다.
    private void hardDelete(ChatMessageSaveCommand command) {
        hardDelete(ChatMessageHardDeleteCommand.dueToSaveTimeout(command), 1);
    }

    private void hardDelete(ChatMessageHardDeleteCommand command, int attempt) {
        chatMessageCommandPort.hardDelete(command).whenComplete((result, error) -> {
            if (error == null) {
                return;
            }

            ChatMessageCommandFailureCode code = ChatMessageCommandException.resolveCode(error);
            if (attempt < HARD_DELETE_MAX_ATTEMPTS && isRetryable(code)) {
                long delayMs = HARD_DELETE_INITIAL_BACKOFF_MS << (attempt - 1);
                CompletableFuture.runAsync(
                        () -> hardDelete(command, attempt + 1),
                        CompletableFuture.delayedExecutor(delayMs, TimeUnit.MILLISECONDS, chatMessageAckExecutor)
                );
                return;
            }

            if (code.isRecordable()) {
                chatMessageMetricsPort.recordHardDeleteFailure(code);
            }

            log.warn(
                    "[grpc] chat body hardDelete failed. messageId={}, roomId={}, code={}, attempts={}",
                    command.messageId(),
                    command.roomId(),
                    code,
                    attempt,
                    error
            );
        });
    }

    private static boolean isRetryable(ChatMessageCommandFailureCode code) {
        return code == ChatMessageCommandFailureCode.UNAVAILABLE
                || code == ChatMessageCommandFailureCode.DEADLINE_EXCEEDED
                || code == ChatMessageCommandFailureCode.RESOURCE_EXHAUSTED;
    }
}
