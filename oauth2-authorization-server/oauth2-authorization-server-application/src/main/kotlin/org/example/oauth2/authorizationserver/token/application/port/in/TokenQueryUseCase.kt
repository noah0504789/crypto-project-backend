package org.example.oauth2.authorizationserver.token.application.port.`in`

interface TokenQueryUseCase {

    fun findAccessToken(clientRegistrationId: String, username: String): String?

    fun findRefreshToken(clientRegistrationId: String, username: String): String?

    fun isBlacklisted(accessToken: String): Boolean
}
