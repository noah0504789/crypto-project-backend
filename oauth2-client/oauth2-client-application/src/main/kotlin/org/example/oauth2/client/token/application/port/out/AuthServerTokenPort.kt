package org.example.oauth2.client.token.application.port.out

interface AuthServerTokenPort {

    fun findAccessToken(clientRegistrationId: String, username: String): String?

    fun findRefreshToken(clientRegistrationId: String, username: String): String?

    fun registerBlacklist(accessToken: String): Boolean

    fun saveTokens(
        clientRegistrationId: String,
        email: String,
        claims: Map<String, Any>,
        accessToken: String,
        refreshToken: String?,
    ): Boolean

    fun removeTokens(email: String): Boolean
}
