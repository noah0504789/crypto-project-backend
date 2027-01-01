package org.example.oauth2.client.user.application.service

import org.example.oauth2.client.user.application.service.command.UserSignInCommand
import org.example.oauth2.client.user.application.service.result.UserAccountResult
import org.example.oauth2.client.user.port.`in`.UserSignInUseCase
import org.example.oauth2.client.user.port.out.UserPort
import org.springframework.stereotype.Service

@Service
class UserSignInService(private val userPort: UserPort) : UserSignInUseCase {

    override fun findOrSignUp(command: UserSignInCommand): UserAccountResult =
        userPort.findByEmail(command.email)
            .orElseGet { userPort.signUpOauth2(command.providerSub, command.email, command.nickname) }
}
