package org.example.oauth2.authorizationserver.token.application.port.out;

import java.util.Map;

public interface AccessTokenPort {

    String findValue(String clientRegistrationId, String username);

    Map<String, String> findClaims(String accessToken);

    boolean existsByToken(String accessToken);
}
