package org.example.chat.chatmessage.adapter.`in`.grpc

import org.example.chat.chatmessage.application.service.command.ChatMessageSaveCommand
import org.example.chat.chatmessage.application.service.result.ChatMessageDeleteOutcome
import org.example.chat.chatmessage.application.service.result.ChatMessageSaveResult
import org.example.grpc.chatmessage.GrpcChatMessageHardDeleteResponse
import org.example.grpc.chatmessage.GrpcChatMessageRequest
import org.example.grpc.chatmessage.GrpcChatMessageResponse
import org.springframework.stereotype.Component

@Component
class GrpcChatMessageMapper {

    fun toSaveCommand(request: GrpcChatMessageRequest): ChatMessageSaveCommand = ChatMessageSaveCommand(
        request.messageId,
        request.roomId,
        request.writerId,
        request.content,
        request.clientMessageId,
    )

    fun toSaveResponse(result: ChatMessageSaveResult): GrpcChatMessageResponse =
        GrpcChatMessageResponse.newBuilder()
            .setSuccess(true)
            .setId(result.id)
            .setTs(result.ts)
            .build()

    fun toHardDeleteResponse(messageId: String, outcome: ChatMessageDeleteOutcome): GrpcChatMessageHardDeleteResponse =
        GrpcChatMessageHardDeleteResponse.newBuilder()
            .setSuccess(true)
            .setMessageId(messageId)
            .setDeleted(outcome == ChatMessageDeleteOutcome.DELETED)
            .setAlreadyDeleted(outcome == ChatMessageDeleteOutcome.ALREADY_DELETED)
            .setNotFound(outcome == ChatMessageDeleteOutcome.NOT_FOUND)
            .build()
}
