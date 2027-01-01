package org.example.oauth2.authorizationserver.token.application.port.out

interface RefreshTokenPort {

    fun cache(refreshToken: String, clientRegistrationId: String, email: String)

    fun findValue(clientRegistrationId: String, username: String): String?

    fun findEmail(clientRegistrationId: String, token: String): String?

    fun existsByToken(clientRegistrationId: String, refreshToken: String): Boolean
}
