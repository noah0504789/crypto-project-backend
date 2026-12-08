package org.example.oauth2.client.token.application.port.in;

public interface RefreshTokenUseCase {

    String findValue(String clientRegistrationId, String username);

    ReissuedTokens reissue(String refreshToken);

    record ReissuedTokens(String accessToken, String refreshToken) {
    }
}
