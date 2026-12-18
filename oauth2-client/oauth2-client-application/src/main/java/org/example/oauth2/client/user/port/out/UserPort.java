package org.example.oauth2.client.user.port.out;

import org.example.oauth2.client.user.application.service.result.UserAccountResult;

import java.util.Optional;

public interface UserPort {

    Optional<UserAccountResult> findByEmail(String email);

    UserAccountResult signUpOauth2(String sub, String email, String nickname);
}
