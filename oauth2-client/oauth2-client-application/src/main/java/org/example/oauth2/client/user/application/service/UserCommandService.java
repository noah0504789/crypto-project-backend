package org.example.oauth2.client.user.application.service;

import lombok.RequiredArgsConstructor;
import org.example.oauth2.client.user.application.service.command.UserSignInCommand;
import org.example.oauth2.client.user.application.service.result.UserAccountResult;
import org.example.oauth2.client.user.port.in.UserSignInUseCase;
import org.example.oauth2.client.user.port.out.UserPort;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class UserCommandService implements UserSignInUseCase {

    private final UserPort userPort;

    @Override
    public UserAccountResult findOrSignUp(UserSignInCommand command) {
        return userPort.findByEmail(command.email())
                .orElseGet(() -> userPort.signUpOauth2(command.providerSub(), command.email(), command.nickname()));
    }
}
