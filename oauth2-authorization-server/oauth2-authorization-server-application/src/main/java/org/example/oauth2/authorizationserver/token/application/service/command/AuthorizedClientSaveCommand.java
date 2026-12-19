package org.example.oauth2.authorizationserver.token.application.service.command;

import java.util.Map;

public record AuthorizedClientSaveCommand(
        String clientRegistrationId,
        String email,
        String accessToken,
        String refreshToken,
        Map<String, String> claims
) {
}
