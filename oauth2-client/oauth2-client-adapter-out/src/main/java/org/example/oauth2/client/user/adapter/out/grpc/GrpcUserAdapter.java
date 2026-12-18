package org.example.oauth2.client.user.adapter.out.grpc;

import lombok.RequiredArgsConstructor;
import org.example.common.grpc.client.GrpcFutures;
import org.example.common.time.ServiceTimeConverter;
import org.example.grpc.user.GrpcUser;
import org.example.oauth2.client.user.application.service.result.UserAccountResult;
import org.example.oauth2.client.user.port.out.UserPort;
import org.example.user.client.UserClient;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class GrpcUserAdapter implements UserPort {

    private final UserClient userClient;

    @Override
    public Optional<UserAccountResult> findByEmail(String email) {
        return Optional.of(GrpcFutures.join(userClient.findByEmail(email)))
                .filter(response -> response.hasUser())
                .map(response -> toResult(response.getUser()));
    }

    @Override
    public UserAccountResult signUpOauth2(String sub, String email, String nickname) {
        return toResult(GrpcFutures.join(userClient.signUpOauth2(sub, email, nickname)).getUser());
    }

    private UserAccountResult toResult(GrpcUser user) {
        return new UserAccountResult(
                user.getId(),
                user.getSub(),
                user.getNickname(),
                user.getEmail(),
                user.getRolesList(),
                user.hasCreatedAt()
                        ? ServiceTimeConverter.toLocalDateTime(
                                Instant.ofEpochSecond(
                                        user.getCreatedAt().getSeconds(),
                                        user.getCreatedAt().getNanos()))
                        : null
        );
    }
}
