package org.example.oauth2.client.token.application.service

import org.example.oauth2.client.exception.OAuth2ClientInfrastructureException
import org.example.oauth2.client.properties.InternalAuthServerProperties
import org.example.oauth2.client.token.application.port.`in`.RefreshTokenUseCase
import org.example.oauth2.client.token.application.port.`in`.RefreshTokenUseCase.ReissuedTokens
import org.example.oauth2.client.token.application.port.out.AuthServerTokenPort
import org.springframework.security.oauth2.client.endpoint.OAuth2AccessTokenResponseClient
import org.springframework.security.oauth2.client.endpoint.OAuth2RefreshTokenGrantRequest
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository
import org.springframework.security.oauth2.core.OAuth2AccessToken
import org.springframework.security.oauth2.core.OAuth2RefreshToken
import org.springframework.stereotype.Service

@Service
class RefreshTokenService(
    private val authServerTokenPort: AuthServerTokenPort,
    private val clientRegistrationRepository: ClientRegistrationRepository,
    private val refreshTokenResponseClient: OAuth2AccessTokenResponseClient<OAuth2RefreshTokenGrantRequest>,
    private val internalAuthServerProperties: InternalAuthServerProperties,
) : RefreshTokenUseCase {

    override fun findValue(clientRegistrationId: String, username: String): String? =
        authServerTokenPort.findRefreshToken(clientRegistrationId, username)

    override fun reissue(refreshToken: String): ReissuedTokens {
        val clientRegistrationId = internalAuthServerProperties.clientRegistrationId
        val clientRegistration = clientRegistrationRepository.findByRegistrationId(clientRegistrationId)
            ?: throw OAuth2ClientInfrastructureException(
                "ClientRegistration not found. clientRegistrationId=$clientRegistrationId",
            )

        val response = refreshTokenResponseClient.getTokenResponse(
            OAuth2RefreshTokenGrantRequest(
                clientRegistration,
                placeholderAccessTokenForRefreshGrant(),
                OAuth2RefreshToken(refreshToken, null),
            ),
        )

        return ReissuedTokens(response.accessToken.tokenValue, response.refreshToken?.tokenValue)
    }

    private fun placeholderAccessTokenForRefreshGrant(): OAuth2AccessToken =
        OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER, "not-used", null, null)
}
