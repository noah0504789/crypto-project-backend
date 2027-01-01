package org.example.oauth2.client.token.application.service

import org.example.oauth2.client.token.application.port.out.AuthServerTokenPort
import org.springframework.stereotype.Service

@Service
class AccessTokenService(private val authServerTokenPort: AuthServerTokenPort) {

    fun findValue(clientRegistrationId: String, username: String): String? =
        authServerTokenPort.findAccessToken(clientRegistrationId, username)
}
