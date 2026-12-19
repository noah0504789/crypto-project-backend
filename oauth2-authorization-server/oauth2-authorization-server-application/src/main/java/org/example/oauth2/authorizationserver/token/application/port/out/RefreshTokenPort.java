package org.example.oauth2.authorizationserver.token.application.port.out;


public interface RefreshTokenPort {

    void cache(String refreshToken, String clientRegistrationId, String email);

    String findValue(String clientRegistrationId, String username);

    String findEmail(String clientRegistrationId, String token);

    boolean existsByToken(String clientRegistrationId, String refreshToken);
}
