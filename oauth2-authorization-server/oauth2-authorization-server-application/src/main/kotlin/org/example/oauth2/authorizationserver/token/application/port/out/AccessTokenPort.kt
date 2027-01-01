package org.example.oauth2.authorizationserver.token.application.port.out

interface AccessTokenPort {

    fun findValue(clientRegistrationId: String, username: String): String?

    fun findClaims(accessToken: String): Map<String, String>

    fun existsByToken(accessToken: String): Boolean
}
