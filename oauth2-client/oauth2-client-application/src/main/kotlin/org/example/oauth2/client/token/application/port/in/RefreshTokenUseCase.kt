package org.example.oauth2.client.token.application.port.`in`

interface RefreshTokenUseCase {

    fun findValue(clientRegistrationId: String, username: String): String?

    fun reissue(refreshToken: String): ReissuedTokens

    @JvmRecord
    data class ReissuedTokens(val accessToken: String, val refreshToken: String?)
}
