package org.example.oauth2.client.user.port.`in`

import org.example.oauth2.client.user.application.service.command.UserSignInCommand
import org.example.oauth2.client.user.application.service.result.UserAccountResult

interface UserSignInUseCase {
    fun findOrSignUp(command: UserSignInCommand): UserAccountResult
}
