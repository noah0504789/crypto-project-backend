package org.example.websocket.gateway.chatmessage.application.service

import org.example.websocket.gateway.chatmessage.application.exception.ChatMessageCommandException
import org.example.websocket.gateway.chatmessage.application.exception.ChatMessageCommandFailureCode
import org.example.websocket.gateway.chatmessage.application.port.`in`.ChatMessageSendUseCase
import org.example.websocket.gateway.chatmessage.application.port.out.ChatMessageAckPort
import org.example.websocket.gateway.chatmessage.application.port.out.ChatMessageCommandPort
import org.example.websocket.gateway.chatmessage.application.port.out.ChatMessageMetricsPort
import org.example.websocket.gateway.chatmessage.application.port.out.MessageIdGeneratePort
import org.example.websocket.gateway.chatmessage.application.service.command.ChatMessageHardDeleteCommand
import org.example.websocket.gateway.chatmessage.application.service.command.ChatMessageSaveCommand
import org.example.websocket.gateway.chatmessage.application.service.command.ChatMessageSendCommand
import org.example.websocket.gateway.chatmessage.application.service.result.ChatMessageAckResult
import org.example.websocket.gateway.chatmessage.application.service.result.ChatMessageSendResult
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

@Service
class ChatMessageSendService(
    private val chatMessageCommandPort: ChatMessageCommandPort,
    private val messageIdGeneratePort: MessageIdGeneratePort,
    private val chatMessageAckPort: ChatMessageAckPort,
    private val chatMessageMetricsPort: ChatMessageMetricsPort,
    // Executor 빈이 여럿이라 이 이름으로 빈이 골라진다. 이름을 바꾸지 않는다.
    private val chatMessageAckExecutor: Executor,
) : ChatMessageSendUseCase {

    private val log = LoggerFactory.getLogger(javaClass)

    // 콜백 실행 스레드를 명시한다. 생략하면 gRPC 응답 스레드(상한 없는 캐시 풀)에서 돈다.
    // 성공·실패를 한 분기에서 받는다. thenAccept 뒤에 exceptionally 를 붙이면 성공 ACK 전송 실패가
    // 저장 실패로 섞여, 저장에 성공한 메시지에 실패 ACK 가 나간다(클라이언트 재전송 유발).
    override fun send(command: ChatMessageSendCommand) {
        val saveCommand = ChatMessageSaveCommand.of(command, messageIdGeneratePort.generate())

        chatMessageCommandPort.save(saveCommand)
            .whenCompleteAsync({ result, error: Throwable? ->
                try {
                    if (error != null) {
                        handleSaveError(saveCommand, error)
                    } else {
                        sendSuccessAck(saveCommand, result)
                    }
                } catch (callbackError: Exception) {
                    logSendFailure(saveCommand, callbackError)
                } catch (fatalError: Error) {
                    // 이 서비스가 처리할 수 있는 실패가 아니다. 버려지는 future 에 담겨
                    // 흔적이 사라지므로 남기기만 하고 다시 던진다.
                    logSendFailure(saveCommand, fatalError)
                    throw fatalError
                }
            }, chatMessageAckExecutor)
    }

    // send 는 fire-and-forget 이라 반환 future 를 아무도 받지 않는다. 콜백이 던진 예외를
    // CompletableFuture 가 그 future 에 담아 버리고 끝나므로, 직접 잡아 남긴다.
    private fun logSendFailure(command: ChatMessageSaveCommand, error: Throwable) {
        log.error(
            "[stomp] chat message send callback failed. messageId={}, roomId={}",
            command.messageId,
            command.roomId,
            error,
        )
    }

    private fun sendSuccessAck(command: ChatMessageSaveCommand, result: ChatMessageSendResult) =
        chatMessageAckPort.success(command.writerId, ChatMessageAckResult.from(command, result))

    private fun handleSaveError(command: ChatMessageSaveCommand, error: Throwable) {
        val code = ChatMessageCommandException.resolveCode(error)

        if (code.isRecordable) {
            chatMessageMetricsPort.recordSaveFailure(code)
        }

        if (shouldHardDelete(code)) {
            hardDelete(command)
        }

        chatMessageAckPort.failure(command.writerId, command.clientMessageId, code.name)
    }

    private fun shouldHardDelete(code: ChatMessageCommandFailureCode): Boolean =
        code == ChatMessageCommandFailureCode.DEADLINE_EXCEEDED

    // 저장 응답이 끊겨도 chat 이 삭제 표식을 남기면 뒤늦은 저장이 막힌다. 표식이 남지 않는 건 삭제 요청이 도달하지 못했을 때뿐이라,
    // 일시적인 실패만 같은 messageId·roomId 로 간격을 두고 다시 보낸다. chat 도 안에서 재시도하므로 총 시도를 작게 묶는다.
    // 삭제는 같은 ID 에서 멱등이라(chat 이 이미 표식이면 집계를 바꾸지 않는다) 응답만 유실돼 다시 보내도 안전하다.
    private fun hardDelete(command: ChatMessageSaveCommand) =
        hardDelete(ChatMessageHardDeleteCommand.dueToSaveTimeout(command), 1)

    private fun hardDelete(command: ChatMessageHardDeleteCommand, attempt: Int) {
        chatMessageCommandPort.hardDelete(command).whenComplete { _, error: Throwable? ->
            if (error == null) {
                return@whenComplete
            }

            val code = ChatMessageCommandException.resolveCode(error)
            if (attempt < HARD_DELETE_MAX_ATTEMPTS && isRetryable(code)) {
                val delayMs = HARD_DELETE_INITIAL_BACKOFF_MS shl (attempt - 1)
                CompletableFuture.runAsync(
                    { hardDelete(command, attempt + 1) },
                    CompletableFuture.delayedExecutor(delayMs, TimeUnit.MILLISECONDS, chatMessageAckExecutor),
                )
                return@whenComplete
            }

            if (code.isRecordable) {
                chatMessageMetricsPort.recordHardDeleteFailure(code)
            }

            log.warn(
                "[grpc] chat body hardDelete failed. messageId={}, roomId={}, code={}, attempts={}",
                command.messageId,
                command.roomId,
                code,
                attempt,
                error,
            )
        }
    }

    private fun isRetryable(code: ChatMessageCommandFailureCode): Boolean =
        when (code) {
            ChatMessageCommandFailureCode.UNAVAILABLE,
            ChatMessageCommandFailureCode.DEADLINE_EXCEEDED,
            ChatMessageCommandFailureCode.RESOURCE_EXHAUSTED,
            -> true

            else -> false
        }

    private companion object {
        const val HARD_DELETE_MAX_ATTEMPTS = 3
        const val HARD_DELETE_INITIAL_BACKOFF_MS = 200L
    }
}
