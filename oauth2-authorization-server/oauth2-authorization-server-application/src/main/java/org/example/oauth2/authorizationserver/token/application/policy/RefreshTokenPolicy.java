package org.example.oauth2.authorizationserver.token.application.policy;

import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AccessTokenAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;

public interface RefreshTokenPolicy {

    OAuth2RefreshToken resolve(
            String grantType,
            OAuth2AccessTokenAuthenticationToken authentication,
            Authentication principal,
            RegisteredClient registeredClient
    );

    boolean shouldSave(
            String grantType,
            OAuth2AccessTokenAuthenticationToken authentication
    );
}
