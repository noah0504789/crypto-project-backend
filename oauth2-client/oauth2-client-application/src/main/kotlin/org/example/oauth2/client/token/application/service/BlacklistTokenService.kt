package org.example.oauth2.client.token.application.service

import org.example.oauth2.client.token.application.port.`in`.BlacklistTokenUseCase
import org.example.oauth2.client.token.application.port.out.AuthServerTokenPort
import org.springframework.stereotype.Service

@Service
class BlacklistTokenService(private val authServerTokenPort: AuthServerTokenPort) : BlacklistTokenUseCase {

    override fun register(accessToken: String): Boolean = authServerTokenPort.registerBlacklist(accessToken)
}
