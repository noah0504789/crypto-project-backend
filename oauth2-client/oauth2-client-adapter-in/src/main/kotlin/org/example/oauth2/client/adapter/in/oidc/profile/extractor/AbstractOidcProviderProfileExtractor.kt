package org.example.oauth2.client.adapter.`in`.oidc.profile.extractor

import org.example.oauth2.client.user.application.service.command.UserSignInCommand
import org.springframework.security.oauth2.core.OAuth2AuthenticationException
import org.springframework.security.oauth2.core.OAuth2Error
import org.springframework.security.oauth2.core.oidc.OidcIdToken
import org.springframework.security.oauth2.core.oidc.user.OidcUser

abstract class AbstractOidcProviderProfileExtractor : OidcProviderProfileExtractor {

    final override fun supports(clientRegistrationId: String): Boolean = registrationId() == clientRegistrationId

    final override fun extract(idToken: OidcIdToken, oidcUser: OidcUser): UserSignInCommand {
        val providerSub = firstText(idToken.subject)
            ?: throw missingClaim("missing_sub", "OIDC subject claim is missing")
        val email = firstText(idToken.email, oidcUser.email)
            ?: throw missingClaim("missing_email", "OIDC email claim is missing")
        val nickname = firstText(nicknameClaim(oidcUser), oidcUser.getClaimAsString("name")) ?: email

        return UserSignInCommand(providerSub, email, nickname)
    }

    protected abstract fun registrationId(): String

    protected abstract fun nicknameClaim(oidcUser: OidcUser): String?

    private fun missingClaim(errorCode: String, message: String): OAuth2AuthenticationException =
        OAuth2AuthenticationException(OAuth2Error(errorCode), message)

    private fun firstText(vararg values: String?): String? = values.firstOrNull { !it.isNullOrBlank() }
}
