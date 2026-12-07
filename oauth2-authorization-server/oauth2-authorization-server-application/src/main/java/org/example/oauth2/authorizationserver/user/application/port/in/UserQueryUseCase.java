package org.example.oauth2.authorizationserver.user.application.port.in;

import org.example.contract.user.UserResponse;

import java.util.Optional;

public interface UserQueryUseCase {

    Optional<UserResponse> findByEmail(String email);
}
