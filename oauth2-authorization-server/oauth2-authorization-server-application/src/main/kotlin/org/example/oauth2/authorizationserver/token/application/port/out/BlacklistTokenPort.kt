package org.example.oauth2.authorizationserver.token.application.port.out

interface BlacklistTokenPort {

    fun register(accessToken: String)

    fun existsByAccessToken(accessToken: String): Boolean
}
