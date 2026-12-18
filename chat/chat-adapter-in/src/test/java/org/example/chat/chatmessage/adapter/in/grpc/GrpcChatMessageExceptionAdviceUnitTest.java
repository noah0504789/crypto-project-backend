package org.example.chat.chatmessage.adapter.in.grpc;

import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import org.example.chat.chatmessage.application.exception.ChatMessagePersistException;
import org.example.chat.chatmessage.adapter.in.grpc.exception.GrpcChatMessageExceptionAdvice;
import org.example.chat.chatmessage.adapter.in.grpc.exception.ChatMessageGrpcCancelledException;
import org.example.chat.chatmessage.domain.model.ChatMessage;
import org.example.chat.chatroom.application.exception.ChatRoomNotFoundException;
import org.example.chat.exception.TemporaryChatPersistenceException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

class GrpcChatMessageExceptionAdviceUnitTest {

    private final GrpcChatMessageExceptionAdvice sut = new GrpcChatMessageExceptionAdvice();

    private final String messageId = "100000000000000000000001";
    private final String roomId = "000000000000000000000001";

    @Test
    @DisplayName("ChatRoomNotFoundException은 NOT_FOUND로 변환한다")
    void handleChatRoomNotFound() {
        // given
        ChatRoomNotFoundException exception = new ChatRoomNotFoundException(roomId);

        // when
        StatusRuntimeException result = sut.handleChatRoomNotFound(exception);

        // then
        assertThat(result.getStatus().getCode()).isEqualTo(Status.Code.NOT_FOUND);
        assertThat(result.getStatus().getDescription()).isEqualTo(exception.getMessage());
    }

    @Test
    @DisplayName("일시적 저장 실패(TemporaryChatPersistenceException)는 UNAVAILABLE 로 변환해 게이트웨이가 재시도할 수 있게 한다")
    void handleTemporary() {
        // when
        StatusRuntimeException result = sut.handleTemporary(new TemporaryChatPersistenceException("mongo timeout", null));

        // then
        assertThat(result.getStatus().getCode()).isEqualTo(Status.Code.UNAVAILABLE);
    }

    @Test
    @DisplayName("IllegalArgumentException은 INVALID_ARGUMENT로 변환한다")
    void handleIllegalArgument() {
        // given
        IllegalArgumentException exception = new IllegalArgumentException("invalid request");

        // when
        StatusRuntimeException result = sut.handleIllegalArgument(exception);

        // then
        assertThat(result.getStatus().getCode()).isEqualTo(Status.Code.INVALID_ARGUMENT);
        assertThat(result.getStatus().getDescription()).isEqualTo("invalid request");
    }

    @Test
    @DisplayName("StatusRuntimeException은 그대로 반환한다")
    void handleStatusRuntimeException() {
        // given
        StatusRuntimeException exception = Status.PERMISSION_DENIED
                .withDescription("permission denied")
                .asRuntimeException();

        // when
        StatusRuntimeException result = sut.handleStatusRuntimeException(exception);

        // then
        assertThat(result).isSameAs(exception);
        assertThat(result.getStatus().getCode()).isEqualTo(Status.Code.PERMISSION_DENIED);
        assertThat(result.getStatus().getDescription()).isEqualTo("permission denied");
    }

    @Test
    @DisplayName("알 수 없는 예외는 INTERNAL로 변환한다")
    void handleUnknown() {
        // given
        RuntimeException exception = new RuntimeException("unknown error");

        // when
        StatusRuntimeException result = sut.handleUnknown(exception);

        // then
        assertThat(result.getStatus().getCode()).isEqualTo(Status.Code.INTERNAL);
        assertThat(result.getStatus().getDescription()).isEqualTo("unexpected grpc server error");
    }

    @Test
    @DisplayName("Cancelled 예외는 CANCELLED로 변환한다")
    void handleCancelled() {
        // given
        ChatMessageGrpcCancelledException exception = new ChatMessageGrpcCancelledException("client cancelled");

        // when
        StatusRuntimeException result = sut.handleCancelled(exception);

        // then
        assertThat(result.getStatus().getCode()).isEqualTo(Status.Code.CANCELLED);
        assertThat(result.getStatus().getDescription()).isEqualTo("client cancelled");
    }

    @Test
    @DisplayName("Persist 예외는 INTERNAL로 변환한다")
    void handlePersist() {
        // given
        ChatMessage rollbackTarget = chatMessage();

        ChatMessagePersistException exception = mock(ChatMessagePersistException.class);

        given(exception.getRollbackTarget()).willReturn(rollbackTarget);
        given(exception.getMessage()).willReturn("persist failed");

        // when
        StatusRuntimeException result = sut.handlePersist(exception);

        // then
        assertThat(result.getStatus().getCode()).isEqualTo(Status.Code.INTERNAL);
        assertThat(result.getStatus().getDescription())
                .isEqualTo("chat message event publish failed");

    }

    private ChatMessage chatMessage() {
        return ChatMessage.create(
                messageId, roomId, "writer-1", "hello", LocalDateTime.of(2026, 1, 1, 10, 0)
        );
    }
}
