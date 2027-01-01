package org.example.oauth2.client.adapter.`in`.oidc.profile.extractor

import org.example.oauth2.client.user.application.service.command.UserSignInCommand
import org.springframework.security.oauth2.core.oidc.OidcIdToken
import org.springframework.security.oauth2.core.oidc.user.OidcUser

interface OidcProviderProfileExtractor {

    fun supports(clientRegistrationId: String): Boolean

    fun extract(idToken: OidcIdToken, oidcUser: OidcUser): UserSignInCommand
}
