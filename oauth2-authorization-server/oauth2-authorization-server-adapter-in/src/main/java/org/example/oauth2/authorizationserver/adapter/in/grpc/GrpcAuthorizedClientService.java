package org.example.oauth2.authorizationserver.adapter.in.grpc;

import com.google.protobuf.BoolValue;
import io.grpc.stub.StreamObserver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.devh.boot.grpc.server.service.GrpcService;
import org.example.grpc.auth.AuthorizedClientServiceGrpc;
import org.example.grpc.auth.RemoveAuthorizedClientRequest;
import org.example.grpc.auth.SaveAuthorizedClientRequest;
import org.example.oauth2.authorizationserver.token.application.port.in.TokenCommandUseCase;
import org.example.oauth2.authorizationserver.token.application.service.command.AuthorizedClientSaveCommand;


@Slf4j
@GrpcService
@RequiredArgsConstructor
public class GrpcAuthorizedClientService extends AuthorizedClientServiceGrpc.AuthorizedClientServiceImplBase {

    private final TokenCommandUseCase tokenCommandUseCase;

    @Override
    public void save(SaveAuthorizedClientRequest request, StreamObserver<BoolValue> responseObserver) {
        boolean result = tokenCommandUseCase.saveAuthorizedClient(toCommand(request));

        responseObserver.onNext(BoolValue.of(result));
        responseObserver.onCompleted();
    }

    @Override
    public void remove(RemoveAuthorizedClientRequest request, StreamObserver<BoolValue> responseObserver) {
        boolean result = tokenCommandUseCase.removeAuthorizedClient(request.getEmail());

        responseObserver.onNext(BoolValue.of(result));
        responseObserver.onCompleted();
    }

    private AuthorizedClientSaveCommand toCommand(SaveAuthorizedClientRequest request) {
        return new AuthorizedClientSaveCommand(
                request.getClientRegistrationId(),
                request.getEmail(),
                request.getAccessToken(),
                request.getRefreshToken(),
                request.getClaimsMap()
        );
    }
}
