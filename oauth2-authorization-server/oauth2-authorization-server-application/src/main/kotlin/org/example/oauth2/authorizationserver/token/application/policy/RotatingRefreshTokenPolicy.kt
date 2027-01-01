package org.example.oauth2.authorizationserver.token.application.policy

import org.springframework.security.core.Authentication
import org.springframework.security.oauth2.core.AuthorizationGrantType
import org.springframework.security.oauth2.core.OAuth2RefreshToken
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AccessTokenAuthenticationToken
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient
import org.springframework.security.oauth2.server.authorization.token.DefaultOAuth2TokenContext
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenGenerator
import org.springframework.stereotype.Component

@Component
class RotatingRefreshTokenPolicy(private val tokenGenerator: OAuth2TokenGenerator<*>) : RefreshTokenPolicy {

    override fun resolve(
        grantType: String?,
        authentication: OAuth2AccessTokenAuthenticationToken,
        principal: Authentication,
        registeredClient: RegisteredClient,
    ): OAuth2RefreshToken {
        val context = DefaultOAuth2TokenContext.builder()
            .principal(principal)
            .registeredClient(registeredClient)
            .authorizedScopes(authentication.accessToken.scopes)
            .authorizationGrantType(resolveAuthorizationGrantType(grantType))
            .authorizationGrant(authentication)
            .tokenType(OAuth2TokenType.REFRESH_TOKEN)
            .build()

        return tokenGenerator.generate(context) as? OAuth2RefreshToken
            ?: throw IllegalStateException("Failed to generate refresh token")
    }

    override fun shouldSave(grantType: String?, authentication: OAuth2AccessTokenAuthenticationToken): Boolean = true

    private fun resolveAuthorizationGrantType(grantType: String?): AuthorizationGrantType =
        if (grantType == AuthorizationGrantType.REFRESH_TOKEN.value) {
            AuthorizationGrantType.REFRESH_TOKEN
        } else {
            AuthorizationGrantType.TOKEN_EXCHANGE
        }
}
