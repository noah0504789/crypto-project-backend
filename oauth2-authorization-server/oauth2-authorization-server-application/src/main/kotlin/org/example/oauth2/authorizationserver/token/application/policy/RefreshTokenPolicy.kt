package org.example.oauth2.authorizationserver.token.application.policy

import org.springframework.security.core.Authentication
import org.springframework.security.oauth2.core.OAuth2RefreshToken
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AccessTokenAuthenticationToken
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient

interface RefreshTokenPolicy {

    fun resolve(
        grantType: String?,
        authentication: OAuth2AccessTokenAuthenticationToken,
        principal: Authentication,
        registeredClient: RegisteredClient,
    ): OAuth2RefreshToken

    fun shouldSave(grantType: String?, authentication: OAuth2AccessTokenAuthenticationToken): Boolean
}
