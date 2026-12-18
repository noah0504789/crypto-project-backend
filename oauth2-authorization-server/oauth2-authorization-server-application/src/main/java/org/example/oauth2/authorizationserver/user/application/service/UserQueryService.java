package org.example.oauth2.authorizationserver.user.application.service;

import lombok.RequiredArgsConstructor;
import org.example.oauth2.authorizationserver.user.application.port.in.UserQueryUseCase;
import org.example.oauth2.authorizationserver.user.application.port.out.UserQueryPort;
import org.example.oauth2.authorizationserver.user.application.service.result.UserAuthorityResult;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
@RequiredArgsConstructor
public class UserQueryService implements UserQueryUseCase {

    private final UserQueryPort userQueryPort;

    @Override
    public Optional<UserAuthorityResult> findByEmail(String email) {
        return userQueryPort.findByEmail(email);
    }
}
