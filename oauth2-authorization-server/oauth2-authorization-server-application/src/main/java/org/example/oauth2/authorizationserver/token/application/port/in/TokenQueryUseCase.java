package org.example.oauth2.authorizationserver.token.application.port.in;

public interface TokenQueryUseCase {

    String findAccessToken(String clientRegistrationId, String username);

    String findRefreshToken(String clientRegistrationId, String username);

    boolean isBlacklisted(String accessToken);
}
