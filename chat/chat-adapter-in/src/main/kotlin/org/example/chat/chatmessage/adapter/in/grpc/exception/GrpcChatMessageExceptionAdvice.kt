package org.example.chat.chatmessage.adapter.`in`.grpc.exception

import io.grpc.Status
import io.grpc.StatusRuntimeException
import net.devh.boot.grpc.server.advice.GrpcAdvice
import net.devh.boot.grpc.server.advice.GrpcExceptionHandler
import org.example.chat.chatmessage.application.exception.ChatMessagePersistException
import org.example.chat.chatroom.application.exception.ChatRoomNotFoundException
import org.example.chat.exception.TemporaryChatPersistenceException
import org.example.common.grpc.exception.AbstractGrpcExceptionAdvice
import org.slf4j.LoggerFactory

@GrpcAdvice
class GrpcChatMessageExceptionAdvice : AbstractGrpcExceptionAdvice() {

    private val log = LoggerFactory.getLogger(javaClass)

    @GrpcExceptionHandler(ChatRoomNotFoundException::class)
    fun handleChatRoomNotFound(e: ChatRoomNotFoundException): StatusRuntimeException {
        log.warn("[grpc] NOT_FOUND (custom): {}", e.message)

        return Status.NOT_FOUND.withDescription(e.message).asRuntimeException()
    }

    // 재시도하면 성공할 수 있는 저장 실패다. INTERNAL 로 뭉개면 게이트웨이가 보상 삭제를 다시 시도할지 판단할 수 없다.
    @GrpcExceptionHandler(TemporaryChatPersistenceException::class)
    fun handleTemporary(e: TemporaryChatPersistenceException): StatusRuntimeException {
        log.warn("[grpc] UNAVAILABLE(temporary persistence): {}", e.message, e)

        return Status.UNAVAILABLE.withDescription("temporary chat persistence failure").asRuntimeException()
    }

    @GrpcExceptionHandler(ChatMessageGrpcCancelledException::class)
    fun handleCancelled(e: ChatMessageGrpcCancelledException): StatusRuntimeException {
        log.warn("[grpc] CANCELLED: {}", e.message, e)

        return Status.CANCELLED.withDescription(e.message).asRuntimeException()
    }

    @GrpcExceptionHandler(ChatMessagePersistException::class)
    fun handlePersist(e: ChatMessagePersistException): StatusRuntimeException {
        log.error(
            "[grpc] INTERNAL(outbox): failed to persist chat message outbox events. messageId={}, roomId={}",
            e.rollbackTarget?.id ?: "N/A",
            e.rollbackTarget?.roomId ?: "N/A",
            e,
        )

        return Status.INTERNAL.withDescription("chat message event publish failed").asRuntimeException()
    }
}
