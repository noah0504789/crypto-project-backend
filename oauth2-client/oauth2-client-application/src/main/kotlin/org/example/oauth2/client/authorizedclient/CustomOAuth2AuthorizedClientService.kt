package org.example.oauth2.client.authorizedclient

import org.example.oauth2.client.token.application.service.AccessTokenService
import org.example.oauth2.client.token.application.service.AuthorizedClientTokenService
import org.example.oauth2.client.token.application.service.RefreshTokenService
import org.springframework.security.core.Authentication
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository
import org.springframework.security.oauth2.core.OAuth2AccessToken
import org.springframework.security.oauth2.core.OAuth2RefreshToken
import org.springframework.security.oauth2.core.user.OAuth2User
import org.springframework.stereotype.Component

@Component
class CustomOAuth2AuthorizedClientService(
    private val accessTokenService: AccessTokenService,
    private val refreshTokenService: RefreshTokenService,
    private val authorizedClientTokenService: AuthorizedClientTokenService,
    private val clientRegistrationRepository: ClientRegistrationRepository,
) : OAuth2AuthorizedClientService {

    @Suppress("UNCHECKED_CAST")
    override fun <T : OAuth2AuthorizedClient> loadAuthorizedClient(
        clientRegistrationId: String,
        principalName: String,
    ): T? {
        val clientRegistration = clientRegistrationRepository.findByRegistrationId(clientRegistrationId) ?: return null

        val accessToken = accessTokenService.findValue(clientRegistrationId, principalName)
            ?.takeIf { it.isNotBlank() }
            ?.let { OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER, it, null, null, null) }
            ?: return null
        val refreshToken = refreshTokenService.findValue(clientRegistrationId, principalName)
            ?.takeIf { it.isNotBlank() }
            ?.let { OAuth2RefreshToken(it, null) }

        return OAuth2AuthorizedClient(clientRegistration, principalName, accessToken, refreshToken) as T
    }

    override fun saveAuthorizedClient(authorizedClient: OAuth2AuthorizedClient, authentication: Authentication) {
        authorizedClientTokenService.save(
            authorizedClient.clientRegistration.registrationId,
            authentication.name,
            resolveAttributes(authentication),
            authorizedClient.accessToken.tokenValue,
            authorizedClient.refreshToken?.tokenValue,
        )
    }

    override fun removeAuthorizedClient(clientRegistrationId: String, principalName: String) {
        authorizedClientTokenService.removeAllByEmail(principalName)
    }

    private fun resolveAttributes(authentication: Authentication): Map<String, Any> {
        val principal = authentication.principal

        return if (principal is OAuth2User) principal.attributes else emptyMap()
    }
}
