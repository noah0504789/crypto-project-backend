package org.example.oauth2.authorizationserver.user.application.port.in;

import org.example.oauth2.authorizationserver.user.application.service.result.UserAuthorityResult;

import java.util.Optional;

public interface UserQueryUseCase {

    Optional<UserAuthorityResult> findByEmail(String email);
}
