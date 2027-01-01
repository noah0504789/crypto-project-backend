package org.example.oauth2.authorizationserver.token.application.service

import org.example.oauth2.authorizationserver.token.application.port.`in`.TokenCommandUseCase
import org.example.oauth2.authorizationserver.token.application.port.out.AuthorizedClientPort
import org.example.oauth2.authorizationserver.token.application.port.out.BlacklistTokenPort
import org.example.oauth2.authorizationserver.token.application.service.command.AuthorizedClientSaveCommand
import org.springframework.stereotype.Service

@Service
class TokenCommandService(
    private val blacklistTokenPort: BlacklistTokenPort,
    private val authorizedClientPort: AuthorizedClientPort,
) : TokenCommandUseCase {

    override fun registerBlacklist(accessToken: String) = blacklistTokenPort.register(accessToken)

    override fun saveAuthorizedClient(command: AuthorizedClientSaveCommand): Boolean =
        authorizedClientPort.save(
            command.clientRegistrationId,
            command.email,
            command.accessToken,
            command.refreshToken,
            command.claims,
        )

    override fun removeAuthorizedClient(email: String): Boolean = authorizedClientPort.remove(email)
}
