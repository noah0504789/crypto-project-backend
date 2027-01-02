package org.example.chat.chatmessage.client

import org.example.grpc.chatmessage.GrpcChatMessageHardDeleteRequest
import org.example.grpc.chatmessage.GrpcChatMessageHardDeleteResponse
import org.example.grpc.chatmessage.GrpcChatMessageRequest
import org.example.grpc.chatmessage.GrpcChatMessageResponse
import java.util.concurrent.CompletableFuture

interface ChatMessageClient {

    fun save(request: GrpcChatMessageRequest): CompletableFuture<GrpcChatMessageResponse>

    fun hardDelete(request: GrpcChatMessageHardDeleteRequest): CompletableFuture<GrpcChatMessageHardDeleteResponse>
}
