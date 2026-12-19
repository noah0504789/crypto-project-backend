package org.example.oauth2.authorizationserver.token.application.port.in;

import org.example.oauth2.authorizationserver.token.application.service.command.AuthorizedClientSaveCommand;

public interface TokenCommandUseCase {

    void registerBlacklist(String accessToken);

    boolean saveAuthorizedClient(AuthorizedClientSaveCommand command);

    boolean removeAuthorizedClient(String email);
}
