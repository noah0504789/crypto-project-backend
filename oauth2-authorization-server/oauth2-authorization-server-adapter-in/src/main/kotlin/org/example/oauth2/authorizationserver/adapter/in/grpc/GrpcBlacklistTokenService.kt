package org.example.oauth2.authorizationserver.adapter.`in`.grpc

import com.google.protobuf.BoolValue
import io.grpc.stub.StreamObserver
import net.devh.boot.grpc.server.service.GrpcService
import org.example.grpc.auth.BlacklistTokenServiceGrpc
import org.example.grpc.auth.GrpcExistsBlacklistTokenRequest
import org.example.grpc.auth.GrpcRegisterBlacklistTokenRequest
import org.example.oauth2.authorizationserver.token.application.port.`in`.TokenCommandUseCase
import org.example.oauth2.authorizationserver.token.application.port.`in`.TokenQueryUseCase

@GrpcService
class GrpcBlacklistTokenService(
    private val tokenCommandUseCase: TokenCommandUseCase,
    private val tokenQueryUseCase: TokenQueryUseCase,
) : BlacklistTokenServiceGrpc.BlacklistTokenServiceImplBase() {

    override fun register(request: GrpcRegisterBlacklistTokenRequest, responseObserver: StreamObserver<BoolValue>) {
        tokenCommandUseCase.registerBlacklist(request.accessToken)

        responseObserver.onNext(BoolValue.of(true))
        responseObserver.onCompleted()
    }

    override fun exists(request: GrpcExistsBlacklistTokenRequest, responseObserver: StreamObserver<BoolValue>) {
        val result = tokenQueryUseCase.isBlacklisted(request.accessToken)

        responseObserver.onNext(BoolValue.of(result))
        responseObserver.onCompleted()
    }
}
