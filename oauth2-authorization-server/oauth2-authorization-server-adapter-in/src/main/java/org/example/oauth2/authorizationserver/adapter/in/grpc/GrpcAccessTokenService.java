package org.example.oauth2.authorizationserver.adapter.in.grpc;

import com.google.protobuf.StringValue;
import io.grpc.stub.StreamObserver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.devh.boot.grpc.server.service.GrpcService;
import org.example.grpc.auth.AccessTokenServiceGrpc;
import org.example.grpc.auth.GrpcFindAccessTokenRequest;
import org.example.oauth2.authorizationserver.token.application.port.in.TokenQueryUseCase;

@Slf4j
@GrpcService
@RequiredArgsConstructor
public class GrpcAccessTokenService extends AccessTokenServiceGrpc.AccessTokenServiceImplBase {

    private final TokenQueryUseCase tokenQueryUseCase;

    @Override
    public void findValue(GrpcFindAccessTokenRequest request, StreamObserver<StringValue> responseObserver) {
        String accessToken = tokenQueryUseCase.findAccessToken(request.getClientRegistrationId(), request.getUsername());

        responseObserver.onNext(StringValue.of(accessToken));
        responseObserver.onCompleted();
    }
}
