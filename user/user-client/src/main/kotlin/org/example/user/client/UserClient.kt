package org.example.user.client

import org.example.grpc.user.GrpcFindByEmailResponse
import org.example.grpc.user.GrpcSignUpOauth2Response
import java.util.concurrent.CompletableFuture

interface UserClient {

    fun findByEmail(email: String): CompletableFuture<GrpcFindByEmailResponse>

    fun signUpOauth2(sub: String, email: String, nickname: String): CompletableFuture<GrpcSignUpOauth2Response>
}
