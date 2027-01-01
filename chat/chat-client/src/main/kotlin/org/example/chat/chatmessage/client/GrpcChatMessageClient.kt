package org.example.chat.chatmessage.client

import io.grpc.Channel
import net.devh.boot.grpc.client.inject.GrpcClient
import org.example.chat.chatmessage.client.properties.GrpcChatMessageClientProperties
import org.example.common.grpc.client.GrpcFutures
import org.example.grpc.chatmessage.ChatMessageServiceGrpc
import org.example.grpc.chatmessage.GrpcChatMessageHardDeleteRequest
import org.example.grpc.chatmessage.GrpcChatMessageHardDeleteResponse
import org.example.grpc.chatmessage.GrpcChatMessageRequest
import org.example.grpc.chatmessage.GrpcChatMessageResponse
import org.springframework.stereotype.Service
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

@Service
class GrpcChatMessageClient(
    private val grpcChatMessageClientProperties: GrpcChatMessageClientProperties,
) : ChatMessageClient {

    @GrpcClient("chat-client")
    private lateinit var channel: Channel

    override fun save(request: GrpcChatMessageRequest): CompletableFuture<GrpcChatMessageResponse> =
        GrpcFutures.toCompletableFuture(stub().save(request))

    override fun hardDelete(
        request: GrpcChatMessageHardDeleteRequest,
    ): CompletableFuture<GrpcChatMessageHardDeleteResponse> =
        GrpcFutures.toCompletableFuture(stub().hardDelete(request))

    private fun stub(): ChatMessageServiceGrpc.ChatMessageServiceFutureStub =
        ChatMessageServiceGrpc.newFutureStub(channel)
            .withDeadlineAfter(grpcChatMessageClientProperties.deadlineMillis(), TimeUnit.MILLISECONDS)
}
