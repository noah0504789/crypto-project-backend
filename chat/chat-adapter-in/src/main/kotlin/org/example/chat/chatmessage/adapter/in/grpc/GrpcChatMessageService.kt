package org.example.chat.chatmessage.adapter.`in`.grpc

import io.grpc.Context
import io.grpc.stub.StreamObserver
import net.devh.boot.grpc.server.service.GrpcService
import org.example.chat.chatmessage.adapter.`in`.grpc.exception.ChatMessageGrpcCancelledException
import org.example.chat.chatmessage.application.port.`in`.ChatMessageCommandUseCase
import org.example.grpc.chatmessage.ChatMessageServiceGrpc
import org.example.grpc.chatmessage.GrpcChatMessageHardDeleteRequest
import org.example.grpc.chatmessage.GrpcChatMessageHardDeleteResponse
import org.example.grpc.chatmessage.GrpcChatMessageRequest
import org.example.grpc.chatmessage.GrpcChatMessageResponse
import org.slf4j.LoggerFactory

@GrpcService
class GrpcChatMessageService(
    private val chatMessageCommandUseCase: ChatMessageCommandUseCase,
    private val grpcChatMessageMapper: GrpcChatMessageMapper,
) : ChatMessageServiceGrpc.ChatMessageServiceImplBase() {

    private val log = LoggerFactory.getLogger(javaClass)

    override fun save(request: GrpcChatMessageRequest, responseObserver: StreamObserver<GrpcChatMessageResponse>) {
        throwIfCancelled("before save")

        val result = chatMessageCommandUseCase.save(grpcChatMessageMapper.toSaveCommand(request))

        throwIfCancelled("after save")

        responseObserver.onNext(grpcChatMessageMapper.toSaveResponse(result))
        responseObserver.onCompleted()
    }

    override fun hardDelete(
        request: GrpcChatMessageHardDeleteRequest,
        responseObserver: StreamObserver<GrpcChatMessageHardDeleteResponse>,
    ) {
        throwIfCancelled("before hardDelete")

        val outcome = chatMessageCommandUseCase.hardDelete(request.messageId, request.roomId)

        throwIfCancelled("after hardDelete")

        responseObserver.onNext(grpcChatMessageMapper.toHardDeleteResponse(request.messageId, outcome))
        responseObserver.onCompleted()
    }

    private fun throwIfCancelled(phase: String) {
        if (Context.current().isCancelled) {
            log.warn("[grpc] request cancelled: phase={}", phase)
            throw ChatMessageGrpcCancelledException("client cancelled or deadline exceeded: $phase")
        }
    }
}
