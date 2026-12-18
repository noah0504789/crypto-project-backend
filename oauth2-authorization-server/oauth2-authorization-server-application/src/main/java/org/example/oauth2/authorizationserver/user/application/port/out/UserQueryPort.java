package org.example.oauth2.authorizationserver.user.application.port.out;

import org.example.oauth2.authorizationserver.user.application.service.result.UserAuthorityResult;

import java.util.Optional;

public interface UserQueryPort {

    Optional<UserAuthorityResult> findByEmail(String email);
}
