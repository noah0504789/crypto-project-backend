package org.example.oauth2.client.adapter.`in`.oidc.profile.extractor

import org.springframework.security.oauth2.core.oidc.user.OidcUser
import org.springframework.stereotype.Component

@Component
class GoogleOidcProviderProfileExtractor : AbstractOidcProviderProfileExtractor() {

    override fun registrationId(): String = "google"

    override fun nicknameClaim(oidcUser: OidcUser): String? = oidcUser.fullName
}
