package org.example.oauth2.client.adapter.in.oidc.profile.extractor;

import org.example.oauth2.client.user.application.service.command.UserSignInCommand;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.util.StringUtils;

public abstract class AbstractOidcProviderProfileExtractor implements OidcProviderProfileExtractor {

    @Override
    public final boolean supports(String clientRegistrationId) {
        return registrationId().equals(clientRegistrationId);
    }

    @Override
    public final UserSignInCommand extract(OidcIdToken idToken, OidcUser oidcUser) {
        String providerSub = resolveSub(idToken);
        String email = resolveEmail(idToken, oidcUser);
        String nickname = firstText(
                nicknameClaim(oidcUser),
                oidcUser.getClaimAsString("name"),
                email,
                oidcUser.getName()
        );

        return new UserSignInCommand(providerSub, email, nickname);
    }

    protected abstract String registrationId();

    protected abstract String nicknameClaim(OidcUser oidcUser);

    private String resolveSub(OidcIdToken idToken) {
        String sub = idToken.getSubject();

        if (!StringUtils.hasText(sub)) {
            throw new OAuth2AuthenticationException(
                    new OAuth2Error("missing_sub"),
                    "OIDC subject claim is missing"
            );
        }

        return sub;
    }

    private String resolveEmail(OidcIdToken idToken, OidcUser oidcUser) {
        String email = firstText(idToken.getEmail(), oidcUser.getEmail());

        if (!StringUtils.hasText(email)) {
            throw new OAuth2AuthenticationException(
                    new OAuth2Error("missing_email"),
                    "OIDC email claim is missing"
            );
        }

        return email;
    }

    private String firstText(String... values) {
        for (String value : values) {
            if (StringUtils.hasText(value)) {
                return value;
            }
        }

        return null;
    }
}
