package org.example.oauth2.authorizationserver.adapter.`in`.grpc

import com.google.protobuf.BoolValue
import io.grpc.stub.StreamObserver
import net.devh.boot.grpc.server.service.GrpcService
import org.example.grpc.auth.AuthorizedClientServiceGrpc
import org.example.grpc.auth.RemoveAuthorizedClientRequest
import org.example.grpc.auth.SaveAuthorizedClientRequest
import org.example.oauth2.authorizationserver.token.application.port.`in`.TokenCommandUseCase
import org.example.oauth2.authorizationserver.token.application.service.command.AuthorizedClientSaveCommand

@GrpcService
class GrpcAuthorizedClientService(
    private val tokenCommandUseCase: TokenCommandUseCase,
) : AuthorizedClientServiceGrpc.AuthorizedClientServiceImplBase() {

    override fun save(request: SaveAuthorizedClientRequest, responseObserver: StreamObserver<BoolValue>) {
        val result = tokenCommandUseCase.saveAuthorizedClient(request.toCommand())

        responseObserver.onNext(BoolValue.of(result))
        responseObserver.onCompleted()
    }

    override fun remove(request: RemoveAuthorizedClientRequest, responseObserver: StreamObserver<BoolValue>) {
        val result = tokenCommandUseCase.removeAuthorizedClient(request.email)

        responseObserver.onNext(BoolValue.of(result))
        responseObserver.onCompleted()
    }

    private fun SaveAuthorizedClientRequest.toCommand() = AuthorizedClientSaveCommand(
        clientRegistrationId = clientRegistrationId,
        email = email,
        accessToken = accessToken,
        refreshToken = refreshToken,
        claims = claimsMap,
    )
}
