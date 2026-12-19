package org.example.websocket.gateway.chatmessage.adapter.out.grpc;

import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import org.example.chat.chatmessage.client.ChatMessageClient;
import org.example.common.grpc.exception.GrpcFailureCode;
import org.example.grpc.chatmessage.GrpcChatMessageHardDeleteRequest;
import org.example.grpc.chatmessage.GrpcChatMessageHardDeleteResponse;
import org.example.grpc.chatmessage.GrpcChatMessageRequest;
import org.example.grpc.chatmessage.GrpcChatMessageResponse;
import org.example.websocket.gateway.chatmessage.application.exception.ChatMessageCommandException;
import org.example.websocket.gateway.chatmessage.application.exception.ChatMessageCommandFailureCode;
import org.example.websocket.gateway.chatmessage.application.service.command.ChatMessageHardDeleteCommand;
import org.example.websocket.gateway.chatmessage.application.service.command.ChatMessageSaveCommand;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class GrpcChatMessageCommandAdapterUnitTest {

    @Mock
    private ChatMessageClient chatMessageClient;

    private GrpcChatMessageCommandAdapter sut;

    @BeforeEach
    void setUp() {
        sut = new GrpcChatMessageCommandAdapter(chatMessageClient);
    }

    @Test
    @DisplayName("save 성공 시 gRPC 요청을 생성하고 ChatMessageSendResult를 반환한다")
    void save_shouldReturnResult_whenGrpcResponseReceived() {
        ChatMessageSaveCommand command = new ChatMessageSaveCommand(
                "client-body-id",
                "body-id",
                "room-id",
                "writer-id",
                "hello"
        );

        GrpcChatMessageResponse response = GrpcChatMessageResponse.newBuilder()
                .setSuccess(true)
                .setId("body-id")
                .setTs(12345L)
                .build();
        when(chatMessageClient.save(any())).thenReturn(CompletableFuture.completedFuture(response));

        CompletableFuture<ChatMessageSendResult> future = sut.save(command);

        ArgumentCaptor<GrpcChatMessageRequest> requestCaptor =
                ArgumentCaptor.forClass(GrpcChatMessageRequest.class);

        verify(chatMessageClient).save(requestCaptor.capture());

        GrpcChatMessageRequest request = requestCaptor.getValue();

        assertThat(request.getClientMessageId()).isEqualTo(command.clientMessageId());
        assertThat(request.getMessageId()).isEqualTo(command.messageId());
        assertThat(request.getRoomId()).isEqualTo(command.roomId());
        assertThat(request.getWriterId()).isEqualTo(command.writerId());
        assertThat(request.getContent()).isEqualTo(command.content());

        ChatMessageSendResult result = future.join();

        assertThat(result.success()).isTrue();
        assertThat(result.messageId()).isEqualTo("body-id");
        assertThat(result.timestamp()).isEqualTo(12345L);
    }

    @Test
    @DisplayName("save 중 gRPC DEADLINE_EXCEEDED 는 application 실패 코드 DEADLINE_EXCEEDED 로 번역된다")
    void save_shouldCompleteExceptionally_whenGrpcErrorReceived() {
        ChatMessageSaveCommand command = new ChatMessageSaveCommand(
                "client-body-id",
                "body-id",
                "room-id",
                "writer-id",
                "hello"
        );

        StatusRuntimeException error = Status.DEADLINE_EXCEEDED
                .withDescription("deadline exceeded")
                .asRuntimeException();
        when(chatMessageClient.save(any())).thenReturn(CompletableFuture.failedFuture(error));

        CompletableFuture<ChatMessageSendResult> future = sut.save(command);

        ChatMessageCommandException resolved = extractCommandException(future);

        assertThat(resolved.getCode()).isEqualTo(ChatMessageCommandFailureCode.DEADLINE_EXCEEDED);
    }

    @Test
    @DisplayName("hardDelete 성공 시 gRPC 요청을 생성하고 ChatMessageHardDeleteResult를 반환한다")
    void hardDelete_shouldReturnResult_whenGrpcResponseReceived() {
        ChatMessageHardDeleteCommand command = new ChatMessageHardDeleteCommand(
                "body-id",
                "room-id",
                "save failed after timeout"
        );

        GrpcChatMessageHardDeleteResponse response = GrpcChatMessageHardDeleteResponse.newBuilder()
                .setSuccess(true)
                .setMessageId("body-id")
                .setDeleted(true)
                .setAlreadyDeleted(false)
                .setNotFound(false)
                .build();
        when(chatMessageClient.hardDelete(any())).thenReturn(CompletableFuture.completedFuture(response));

        CompletableFuture<ChatMessageHardDeleteResult> future = sut.hardDelete(command);

        ArgumentCaptor<GrpcChatMessageHardDeleteRequest> requestCaptor =
                ArgumentCaptor.forClass(GrpcChatMessageHardDeleteRequest.class);

        verify(chatMessageClient).hardDelete(requestCaptor.capture());

        GrpcChatMessageHardDeleteRequest request = requestCaptor.getValue();

        assertThat(request.getMessageId()).isEqualTo(command.messageId());
        assertThat(request.getRoomId()).isEqualTo(command.roomId());
        assertThat(request.getReason()).isEqualTo(command.reason());

        ChatMessageHardDeleteResult result = future.join();

        assertThat(result.success()).isTrue();
        assertThat(result.messageId()).isEqualTo("body-id");
        assertThat(result.deleted()).isTrue();
        assertThat(result.alreadyDeleted()).isFalse();
        assertThat(result.notFound()).isFalse();
    }

    @Test
    @DisplayName("hardDelete 중 gRPC CANCELLED 는 application 실패 코드 CANCELLED 로 번역된다")
    void hardDelete_shouldCompleteExceptionally_whenGrpcErrorReceived() {
        ChatMessageHardDeleteCommand command = new ChatMessageHardDeleteCommand(
                "body-id",
                "room-id",
                "save failed after timeout"
        );

        StatusRuntimeException error = Status.CANCELLED
                .withDescription("cancelled")
                .asRuntimeException();
        when(chatMessageClient.hardDelete(any())).thenReturn(CompletableFuture.failedFuture(error));

        CompletableFuture<ChatMessageHardDeleteResult> future = sut.hardDelete(command);

        ChatMessageCommandException resolved = extractCommandException(future);

        assertThat(resolved.getCode()).isEqualTo(ChatMessageCommandFailureCode.CANCELLED);
    }

    @ParameterizedTest
    @EnumSource(GrpcFailureCode.class)
    @DisplayName("gRPC 실패 코드는 같은 이름의 application 실패 코드로 번역된다(실패 ACK errorCode 유지)")
    void save_shouldTranslateEveryGrpcFailureCodeBySameName(GrpcFailureCode grpcCode) {
        ChatMessageSaveCommand command = new ChatMessageSaveCommand(
                "client-body-id",
                "body-id",
                "room-id",
                "writer-id",
                "hello"
        );
        StatusRuntimeException error = Status.fromCode(Status.Code.valueOf(grpcCode.name())).asRuntimeException();
        when(chatMessageClient.save(any())).thenReturn(CompletableFuture.failedFuture(error));

        ChatMessageCommandException resolved = extractCommandException(sut.save(command));

        assertThat(resolved.getCode().name()).isEqualTo(grpcCode.name());
    }

    private ChatMessageCommandException extractCommandException(CompletableFuture<?> future) {
        Throwable cur = future.handle((result, throwable) -> throwable).join();

        while (cur != null) {
            if (cur instanceof ChatMessageCommandException e) {
                return e;
            }

            cur = cur.getCause();
        }

        throw new AssertionError("ChatMessageCommandException not found");
    }
}
