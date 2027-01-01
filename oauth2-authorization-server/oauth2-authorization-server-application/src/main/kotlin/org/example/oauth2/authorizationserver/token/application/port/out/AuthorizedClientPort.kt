package org.example.oauth2.authorizationserver.token.application.port.out

interface AuthorizedClientPort {

    fun save(
        clientRegistrationId: String,
        email: String,
        accessToken: String,
        refreshToken: String,
        claims: Map<String, String>,
    ): Boolean

    fun remove(email: String): Boolean
}
