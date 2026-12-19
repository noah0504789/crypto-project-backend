package org.example.oauth2.authorizationserver.adapter.in.grpc;

import com.google.protobuf.StringValue;
import io.grpc.stub.StreamObserver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.devh.boot.grpc.server.service.GrpcService;
import org.example.grpc.auth.GrpcFindRefreshTokenRequest;
import org.example.grpc.auth.RefreshTokenServiceGrpc;
import org.example.oauth2.authorizationserver.token.application.port.in.TokenQueryUseCase;

@Slf4j
@GrpcService
@RequiredArgsConstructor
public class GrpcRefreshTokenService extends RefreshTokenServiceGrpc.RefreshTokenServiceImplBase {

    private final TokenQueryUseCase tokenQueryUseCase;

    @Override
    public void findValue(GrpcFindRefreshTokenRequest request, StreamObserver<StringValue> responseObserver) {
        String refreshToken = tokenQueryUseCase.findRefreshToken(request.getClientRegistrationId(), request.getUsername());

        responseObserver.onNext(StringValue.of(refreshToken));
        responseObserver.onCompleted();
    }
}
