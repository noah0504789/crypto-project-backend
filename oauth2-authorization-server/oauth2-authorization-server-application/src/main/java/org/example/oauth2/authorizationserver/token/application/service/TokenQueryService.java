package org.example.oauth2.authorizationserver.token.application.service;

import lombok.RequiredArgsConstructor;
import org.example.oauth2.authorizationserver.token.application.port.in.TokenQueryUseCase;
import org.example.oauth2.authorizationserver.token.application.port.out.AccessTokenPort;
import org.example.oauth2.authorizationserver.token.application.port.out.BlacklistTokenPort;
import org.example.oauth2.authorizationserver.token.application.port.out.RefreshTokenPort;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class TokenQueryService implements TokenQueryUseCase {

    private final AccessTokenPort accessTokenPort;
    private final RefreshTokenPort refreshTokenPort;
    private final BlacklistTokenPort blacklistTokenPort;

    @Override
    public String findAccessToken(String clientRegistrationId, String username) {
        return accessTokenPort.findValue(clientRegistrationId, username);
    }

    @Override
    public String findRefreshToken(String clientRegistrationId, String username) {
        return refreshTokenPort.findValue(clientRegistrationId, username);
    }

    @Override
    public boolean isBlacklisted(String accessToken) {
        return blacklistTokenPort.existsByAccessToken(accessToken);
    }
}
