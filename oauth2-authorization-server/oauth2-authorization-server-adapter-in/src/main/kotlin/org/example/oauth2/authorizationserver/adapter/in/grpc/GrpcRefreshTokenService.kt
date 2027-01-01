package org.example.oauth2.authorizationserver.adapter.`in`.grpc

import com.google.protobuf.StringValue
import io.grpc.stub.StreamObserver
import net.devh.boot.grpc.server.service.GrpcService
import org.example.grpc.auth.GrpcFindRefreshTokenRequest
import org.example.grpc.auth.RefreshTokenServiceGrpc
import org.example.oauth2.authorizationserver.token.application.port.`in`.TokenQueryUseCase

@GrpcService
class GrpcRefreshTokenService(
    private val tokenQueryUseCase: TokenQueryUseCase,
) : RefreshTokenServiceGrpc.RefreshTokenServiceImplBase() {

    override fun findValue(request: GrpcFindRefreshTokenRequest, responseObserver: StreamObserver<StringValue>) {
        val refreshToken = tokenQueryUseCase.findRefreshToken(request.clientRegistrationId, request.username)

        responseObserver.onNext(StringValue.of(refreshToken))
        responseObserver.onCompleted()
    }
}
