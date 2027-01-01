package org.example.oauth2.client.token.application.service

import org.example.oauth2.client.token.application.port.out.AuthServerTokenPort
import org.springframework.stereotype.Service

@Service
class AuthorizedClientTokenService(private val authServerTokenPort: AuthServerTokenPort) {

    fun save(
        clientRegistrationId: String,
        email: String,
        claims: Map<String, Any>,
        accessToken: String,
        refreshToken: String?,
    ): Boolean = authServerTokenPort.saveTokens(clientRegistrationId, email, claims, accessToken, refreshToken)

    fun removeAllByEmail(email: String): Boolean = authServerTokenPort.removeTokens(email)
}
