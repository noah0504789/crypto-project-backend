package org.example.oauth2.client.adapter.in.oidc.profile.extractor;

import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Component;

@Component
public class GoogleOidcProviderProfileExtractor extends AbstractOidcProviderProfileExtractor {

    @Override
    protected String registrationId() {
        return "google";
    }

    @Override
    protected String nicknameClaim(OidcUser oidcUser) {
        return oidcUser.getFullName();
    }
}
