package org.example.oauth2.authorizationserver.adapter.`in`.grpc

import com.google.protobuf.StringValue
import io.grpc.stub.StreamObserver
import net.devh.boot.grpc.server.service.GrpcService
import org.example.grpc.auth.AccessTokenServiceGrpc
import org.example.grpc.auth.GrpcFindAccessTokenRequest
import org.example.oauth2.authorizationserver.token.application.port.`in`.TokenQueryUseCase

@GrpcService
class GrpcAccessTokenService(
    private val tokenQueryUseCase: TokenQueryUseCase,
) : AccessTokenServiceGrpc.AccessTokenServiceImplBase() {

    override fun findValue(request: GrpcFindAccessTokenRequest, responseObserver: StreamObserver<StringValue>) {
        val accessToken = tokenQueryUseCase.findAccessToken(request.clientRegistrationId, request.username)

        responseObserver.onNext(StringValue.of(accessToken))
        responseObserver.onCompleted()
    }
}
