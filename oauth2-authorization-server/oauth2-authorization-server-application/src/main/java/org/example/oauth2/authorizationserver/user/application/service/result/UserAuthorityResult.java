package org.example.oauth2.authorizationserver.user.application.service.result;

import java.util.List;

public record UserAuthorityResult(
        String id,
        List<String> roles
) {
}
