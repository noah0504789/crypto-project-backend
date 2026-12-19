package org.example.oauth2.client.adapter.in.oidc.profile.extractor;

import org.example.oauth2.client.user.application.service.command.UserSignInCommand;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

public interface OidcProviderProfileExtractor {

    boolean supports(String clientRegistrationId);

    UserSignInCommand extract(OidcIdToken idToken, OidcUser oidcUser);
}
