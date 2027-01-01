package org.example.oauth2.authorizationserver.user.application.service

import org.example.oauth2.authorizationserver.user.application.port.`in`.UserQueryUseCase
import org.example.oauth2.authorizationserver.user.application.port.out.UserQueryPort
import org.example.oauth2.authorizationserver.user.application.service.result.UserAuthorityResult
import org.springframework.stereotype.Service
import java.util.Optional

@Service
class UserQueryService(private val userQueryPort: UserQueryPort) : UserQueryUseCase {

    override fun findByEmail(email: String): Optional<UserAuthorityResult> = userQueryPort.findByEmail(email)
}
