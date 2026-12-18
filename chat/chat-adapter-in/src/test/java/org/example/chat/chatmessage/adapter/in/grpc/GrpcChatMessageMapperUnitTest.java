package org.example.chat.chatmessage.adapter.in.grpc;

import org.example.chat.chatmessage.application.service.result.ChatMessageDeleteOutcome;
import org.example.grpc.chatmessage.GrpcChatMessageHardDeleteResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

class GrpcChatMessageMapperUnitTest {

    private final GrpcChatMessageMapper sut = new GrpcChatMessageMapper();

    @ParameterizedTest(name = "{0}")
    @EnumSource(ChatMessageDeleteOutcome.class)
    @DisplayName("보상 삭제 결과를 응답의 deleted·alreadyDeleted·notFound 중 하나로만 표시한다")
    void hardDeleteResponseFlags(ChatMessageDeleteOutcome outcome) {
        GrpcChatMessageHardDeleteResponse response = sut.toHardDeleteResponse("message-id", outcome);

        assertThat(response.getSuccess()).isTrue();
        assertThat(response.getMessageId()).isEqualTo("message-id");
        assertThat(response.getDeleted()).isEqualTo(outcome == ChatMessageDeleteOutcome.DELETED);
        assertThat(response.getAlreadyDeleted()).isEqualTo(outcome == ChatMessageDeleteOutcome.ALREADY_DELETED);
        assertThat(response.getNotFound()).isEqualTo(outcome == ChatMessageDeleteOutcome.NOT_FOUND);
    }
}
