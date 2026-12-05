package org.example.chat.chatmessage.adapter.in.grpc.exception;

import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import lombok.extern.slf4j.Slf4j;
import net.devh.boot.grpc.server.advice.GrpcAdvice;
import net.devh.boot.grpc.server.advice.GrpcExceptionHandler;
import org.example.chat.chatroom.application.exception.ChatRoomNotFoundException;
import org.example.chat.chatmessage.application.exception.ChatMessagePersistException;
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
