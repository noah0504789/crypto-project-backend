package org.example.user.client

import io.grpc.Channel
import net.devh.boot.grpc.client.inject.GrpcClient
import org.example.common.grpc.client.GrpcFutures
import org.example.grpc.user.GrpcFindByEmailRequest
import org.example.grpc.user.GrpcFindByEmailResponse
import org.example.grpc.user.GrpcSignUpOauth2Request
import org.example.grpc.user.GrpcSignUpOauth2Response
import org.example.grpc.user.UserServiceGrpc
import org.example.user.client.properties.GrpcUserClientProperties
import org.springframework.stereotype.Service
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

@Service
class GrpcUserClient(private val grpcUserClientProperties: GrpcUserClientProperties) : UserClient {

    @GrpcClient("user-client")
    private lateinit var channel: Channel

    override fun findByEmail(email: String): CompletableFuture<GrpcFindByEmailResponse> {
        val request = GrpcFindByEmailRequest.newBuilder().setEmail(email).build()

        return GrpcFutures.toCompletableFuture(stub().findByEmail(request))
    }

    override fun signUpOauth2(
        sub: String,
        email: String,
        nickname: String,
    ): CompletableFuture<GrpcSignUpOauth2Response> {
        val request = GrpcSignUpOauth2Request.newBuilder()
            .setSub(sub)
            .setEmail(email)
            .setNickname(nickname)
            .build()

        return GrpcFutures.toCompletableFuture(stub().signUpOauth2(request))
    }

    private fun stub(): UserServiceGrpc.UserServiceFutureStub =
        UserServiceGrpc.newFutureStub(channel)
            .withDeadlineAfter(grpcUserClientProperties.deadlineMillis(), TimeUnit.MILLISECONDS)
}
