package org.example.oauth2.authorizationserver.token.application.service

import org.example.oauth2.authorizationserver.token.application.port.`in`.TokenQueryUseCase
import org.example.oauth2.authorizationserver.token.application.port.out.AccessTokenPort
import org.example.oauth2.authorizationserver.token.application.port.out.BlacklistTokenPort
import org.example.oauth2.authorizationserver.token.application.port.out.RefreshTokenPort
import org.springframework.stereotype.Service

@Service
class TokenQueryService(
    private val accessTokenPort: AccessTokenPort,
    private val refreshTokenPort: RefreshTokenPort,
    private val blacklistTokenPort: BlacklistTokenPort,
) : TokenQueryUseCase {

    override fun findAccessToken(clientRegistrationId: String, username: String): String? =
        accessTokenPort.findValue(clientRegistrationId, username)

    override fun findRefreshToken(clientRegistrationId: String, username: String): String? =
        refreshTokenPort.findValue(clientRegistrationId, username)

    override fun isBlacklisted(accessToken: String): Boolean = blacklistTokenPort.existsByAccessToken(accessToken)
}
