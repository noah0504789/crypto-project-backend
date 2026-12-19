package org.example.oauth2.authorizationserver.token.application.service;

import lombok.RequiredArgsConstructor;
import org.example.oauth2.authorizationserver.token.application.port.in.TokenCommandUseCase;
import org.example.oauth2.authorizationserver.token.application.port.out.AuthorizedClientPort;
import org.example.oauth2.authorizationserver.token.application.port.out.BlacklistTokenPort;
import org.example.oauth2.authorizationserver.token.application.service.command.AuthorizedClientSaveCommand;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class TokenCommandService implements TokenCommandUseCase {

    private final BlacklistTokenPort blacklistTokenPort;
    private final AuthorizedClientPort authorizedClientPort;

    @Override
    public void registerBlacklist(String accessToken) {
        blacklistTokenPort.register(accessToken);
    }

    @Override
    public boolean saveAuthorizedClient(AuthorizedClientSaveCommand command) {
        return authorizedClientPort.save(
                command.clientRegistrationId(),
                command.email(),
                command.accessToken(),
                command.refreshToken(),
                command.claims()
        );
    }

    @Override
    public boolean removeAuthorizedClient(String email) {
        return authorizedClientPort.remove(email);
    }
}
