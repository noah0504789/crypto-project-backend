package org.example.oauth2.client.token.application.port.`in`

interface BlacklistTokenUseCase {
    fun register(accessToken: String): Boolean
}
