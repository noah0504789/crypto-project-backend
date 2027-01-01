package org.example.oauth2.client.adapter.`in`.oidc.profile

import org.example.oauth2.client.adapter.`in`.oidc.profile.extractor.OidcProviderProfileExtractor
import org.example.oauth2.client.user.application.service.command.UserSignInCommand
import org.springframework.security.oauth2.core.OAuth2AuthenticationException
import org.springframework.security.oauth2.core.OAuth2Error
import org.springframework.security.oauth2.core.oidc.OidcIdToken
import org.springframework.security.oauth2.core.oidc.user.OidcUser
import org.springframework.stereotype.Component

@Component
class OidcProviderProfileResolver(private val extractors: List<OidcProviderProfileExtractor>) {

    fun resolve(clientRegistrationId: String, idToken: OidcIdToken, oidcUser: OidcUser): UserSignInCommand {
        val extractor = extractors.firstOrNull { it.supports(clientRegistrationId) }
            ?: throw OAuth2AuthenticationException(
                OAuth2Error("unsupported_provider"),
                "Unsupported OIDC provider: $clientRegistrationId",
            )

        return extractor.extract(idToken, oidcUser)
    }
}
