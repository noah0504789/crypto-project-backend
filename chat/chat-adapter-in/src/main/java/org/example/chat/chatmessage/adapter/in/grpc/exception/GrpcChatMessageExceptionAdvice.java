package org.example.chat.chatmessage.adapter.in.grpc.exception;

import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import lombok.extern.slf4j.Slf4j;
import net.devh.boot.grpc.server.advice.GrpcAdvice;
import net.devh.boot.grpc.server.advice.GrpcExceptionHandler;
import org.example.chat.chatroom.application.exception.ChatRoomNotFoundException;
import org.example.chat.chatmessage.application.exception.ChatMessagePersistException;
import org.example.chat.exception.TemporaryChatPersistenceException;
import org.example.common.grpc.exception.AbstractGrpcExceptionAdvice;

@Slf4j
@GrpcAdvice
public class GrpcChatMessageExceptionAdvice extends AbstractGrpcExceptionAdvice {

    @GrpcExceptionHandler(ChatRoomNotFoundException.class)
    public StatusRuntimeException handleChatRoomNotFound(ChatRoomNotFoundException e) {
        log.warn("[grpc] NOT_FOUND (custom): {}", e.getMessage());
        return Status.NOT_FOUND
                .withDescription(e.getMessage())
                .asRuntimeException();
    }

    // 재시도하면 성공할 수 있는 저장 실패다. INTERNAL 로 뭉개면 게이트웨이가 보상 삭제를 다시 시도할지 판단할 수 없다.
    @GrpcExceptionHandler(TemporaryChatPersistenceException.class)
    public StatusRuntimeException handleTemporary(TemporaryChatPersistenceException e) {
        log.warn("[grpc] UNAVAILABLE(temporary persistence): {}", e.getMessage(), e);
        return Status.UNAVAILABLE
                .withDescription("temporary chat persistence failure")
                .asRuntimeException();
    }

    @GrpcExceptionHandler(ChatMessageGrpcCancelledException.class)
    public StatusRuntimeException handleCancelled(ChatMessageGrpcCancelledException e) {
        log.warn("[grpc] CANCELLED: {}", e.getMessage(), e);

        return Status.CANCELLED
                .withDescription(e.getMessage())
                .asRuntimeException();
    }

    @GrpcExceptionHandler(ChatMessagePersistException.class)
    public StatusRuntimeException handlePersist(ChatMessagePersistException e) {
        log.error(
                "[grpc] INTERNAL(outbox): failed to persist chat message outbox events. messageId={}, roomId={}",
                e.getRollbackTarget() != null ? e.getRollbackTarget().getId() : "N/A",
                e.getRollbackTarget() != null ? e.getRollbackTarget().getRoomId() : "N/A",
                e
        );

        return Status.INTERNAL
                .withDescription("chat message event publish failed")
                .asRuntimeException();
    }
}
