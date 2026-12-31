package org.example.user.account.adapter.`in`.grpc

import io.grpc.stub.StreamObserver
import net.devh.boot.grpc.server.service.GrpcService
import org.example.grpc.user.GrpcFindByEmailRequest
import org.example.grpc.user.GrpcFindByEmailResponse
import org.example.grpc.user.GrpcSignUpOauth2Request
import org.example.grpc.user.GrpcSignUpOauth2Response
import org.example.grpc.user.UserServiceGrpc
import org.example.user.account.application.port.`in`.UserCommandUseCase
import org.example.user.account.application.port.`in`.UserQueryUseCase
import org.example.user.account.application.service.command.SignUpOauth2Command

@GrpcService
class GrpcUserService(
    private val userQueryUseCase: UserQueryUseCase,
    private val userCommandUseCase: UserCommandUseCase,
    private val grpcUserMapper: GrpcUserMapper,
) : UserServiceGrpc.UserServiceImplBase() {

    override fun findByEmail(
        request: GrpcFindByEmailRequest,
        responseObserver: StreamObserver<GrpcFindByEmailResponse>,
    ) {
        val response = userQueryUseCase.findByEmailWithRoles(request.email)
            .map(grpcUserMapper::toFindByEmailResponse)
            .orElseGet(grpcUserMapper::emptyFindByEmailResponse)

        responseObserver.onNext(response)
        responseObserver.onCompleted()
    }

    override fun signUpOauth2(
        request: GrpcSignUpOauth2Request,
        responseObserver: StreamObserver<GrpcSignUpOauth2Response>,
    ) {
        val newUser = userCommandUseCase.signUpOauth2(toSignUpOauth2Command(request))

        responseObserver.onNext(grpcUserMapper.toSignUpOauth2Response(newUser))
        responseObserver.onCompleted()
    }

    private fun toSignUpOauth2Command(request: GrpcSignUpOauth2Request): SignUpOauth2Command =
        SignUpOauth2Command(request.sub, request.email, request.nickname)
}
