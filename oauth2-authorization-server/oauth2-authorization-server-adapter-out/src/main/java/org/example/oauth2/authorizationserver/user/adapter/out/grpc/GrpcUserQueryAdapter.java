package org.example.oauth2.authorizationserver.user.adapter.out.grpc;

import lombok.RequiredArgsConstructor;
import org.example.common.grpc.client.GrpcFutures;
import org.example.grpc.user.GrpcUser;
import org.example.oauth2.authorizationserver.user.application.port.out.UserQueryPort;
import org.example.oauth2.authorizationserver.user.application.service.result.UserAuthorityResult;
import org.example.user.client.UserClient;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
@RequiredArgsConstructor
public class GrpcUserQueryAdapter implements UserQueryPort {

    private final UserClient userClient;

    @Override
    public Optional<UserAuthorityResult> findByEmail(String email) {
        return Optional.of(GrpcFutures.join(userClient.findByEmail(email)))
                .filter(response -> response.hasUser())
                .map(response -> toResult(response.getUser()));
    }

    private UserAuthorityResult toResult(GrpcUser user) {
        return new UserAuthorityResult(user.getId(), user.getRolesList());
    }
}
