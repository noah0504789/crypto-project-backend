package org.example.oauth2.client.user.port.in;

import org.example.oauth2.client.user.application.service.command.UserSignInCommand;
import org.example.oauth2.client.user.application.service.result.UserAccountResult;

public interface UserSignInUseCase {

    UserAccountResult findOrSignUp(UserSignInCommand command);
}
