package org.example.websocket.gateway.chatmessage.adapter.out.grpc

import org.example.chat.chatmessage.client.ChatMessageClient
import org.example.common.grpc.client.GrpcFutures
import org.example.common.grpc.exception.GrpcExceptionTranslator
import org.example.common.grpc.exception.GrpcFailureCode
import org.example.grpc.chatmessage.GrpcChatMessageHardDeleteRequest
import org.example.grpc.chatmessage.GrpcChatMessageHardDeleteResponse
import org.example.grpc.chatmessage.GrpcChatMessageRequest
import org.example.grpc.chatmessage.GrpcChatMessageResponse
import org.example.websocket.gateway.chatmessage.application.exception.ChatMessageCommandException
import org.example.websocket.gateway.chatmessage.application.exception.ChatMessageCommandFailureCode
import org.example.websocket.gateway.chatmessage.application.port.out.ChatMessageCommandPort
import org.example.websocket.gateway.chatmessage.application.service.command.ChatMessageHardDeleteCommand
import org.example.websocket.gateway.chatmessage.application.service.command.ChatMessageSaveCommand
import org.example.websocket.gateway.chatmessage.application.service.result.ChatMessageHardDeleteResult
import org.example.websocket.gateway.chatmessage.application.service.result.ChatMessageSendResult
import org.springframework.stereotype.Component
import java.util.concurrent.CompletableFuture

@Component
class GrpcChatMessageCommandAdapter(private val chatMessageClient: ChatMessageClient) : ChatMessageCommandPort {

    override fun save(command: ChatMessageSaveCommand): CompletableFuture<ChatMessageSendResult> =
        GrpcFutures.map(
            chatMessageClient.save(command.toGrpcRequest()),
            { it.toResult() },
            { toCommandException(it) },
        )

    override fun hardDelete(command: ChatMessageHardDeleteCommand): CompletableFuture<ChatMessageHardDeleteResult> =
        GrpcFutures.map(
            chatMessageClient.hardDelete(command.toGrpcRequest()),
            { it.toResult() },
            { toCommandException(it) },
        )

    private fun ChatMessageSaveCommand.toGrpcRequest(): GrpcChatMessageRequest =
        GrpcChatMessageRequest.newBuilder()
            .setClientMessageId(clientMessageId)
            .setMessageId(messageId)
            .setRoomId(roomId)
            .setWriterId(writerId)
            .setContent(content)
            .build()

    private fun ChatMessageHardDeleteCommand.toGrpcRequest(): GrpcChatMessageHardDeleteRequest =
        GrpcChatMessageHardDeleteRequest.newBuilder()
            .setMessageId(messageId)
            .setRoomId(roomId)
            .setReason(reason)
            .build()

    private fun GrpcChatMessageResponse.toResult() = ChatMessageSendResult(
        success = success,
        messageId = id,
        timestamp = ts,
    )

    private fun GrpcChatMessageHardDeleteResponse.toResult() = ChatMessageHardDeleteResult(
        success = success,
        messageId = messageId,
        deleted = deleted,
        alreadyDeleted = alreadyDeleted,
        notFound = notFound,
    )

    private fun toCommandException(error: Throwable) =
        ChatMessageCommandException(toFailureCode(GrpcExceptionTranslator.translate(error).code), error)

    private fun toFailureCode(code: GrpcFailureCode): ChatMessageCommandFailureCode =
        when (code) {
            GrpcFailureCode.DEADLINE_EXCEEDED -> ChatMessageCommandFailureCode.DEADLINE_EXCEEDED
            GrpcFailureCode.CANCELLED -> ChatMessageCommandFailureCode.CANCELLED
            GrpcFailureCode.UNAVAILABLE -> ChatMessageCommandFailureCode.UNAVAILABLE
            GrpcFailureCode.NOT_FOUND -> ChatMessageCommandFailureCode.NOT_FOUND
            GrpcFailureCode.INVALID_ARGUMENT -> ChatMessageCommandFailureCode.INVALID_ARGUMENT
            GrpcFailureCode.FAILED_PRECONDITION -> ChatMessageCommandFailureCode.FAILED_PRECONDITION
            GrpcFailureCode.INTERNAL -> ChatMessageCommandFailureCode.INTERNAL
            GrpcFailureCode.RESOURCE_EXHAUSTED -> ChatMessageCommandFailureCode.RESOURCE_EXHAUSTED
            GrpcFailureCode.UNKNOWN -> ChatMessageCommandFailureCode.UNKNOWN
        }
}
