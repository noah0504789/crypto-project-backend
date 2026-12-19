package org.example.oauth2.authorizationserver.adapter.in.grpc;

import com.google.protobuf.BoolValue;
import io.grpc.stub.StreamObserver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.devh.boot.grpc.server.service.GrpcService;
import org.example.grpc.auth.BlacklistTokenServiceGrpc;
import org.example.grpc.auth.GrpcExistsBlacklistTokenRequest;
import org.example.grpc.auth.GrpcRegisterBlacklistTokenRequest;
import org.example.oauth2.authorizationserver.token.application.port.in.TokenCommandUseCase;
import org.example.oauth2.authorizationserver.token.application.port.in.TokenQueryUseCase;

@Slf4j
@GrpcService
@RequiredArgsConstructor
public class GrpcBlacklistTokenService extends BlacklistTokenServiceGrpc.BlacklistTokenServiceImplBase {

    private final TokenCommandUseCase tokenCommandUseCase;
    private final TokenQueryUseCase tokenQueryUseCase;

    @Override
    public void register(GrpcRegisterBlacklistTokenRequest request, StreamObserver<BoolValue> responseObserver) {
        tokenCommandUseCase.registerBlacklist(request.getAccessToken());

        responseObserver.onNext(BoolValue.of(true));
        responseObserver.onCompleted();
    }

    @Override
    public void exists(GrpcExistsBlacklistTokenRequest request, StreamObserver<BoolValue> responseObserver) {
        boolean result = tokenQueryUseCase.isBlacklisted(request.getAccessToken());

        responseObserver.onNext(BoolValue.of(result));
        responseObserver.onCompleted();
    }
}
