package org.example.user.account.application.port.`in`

import org.example.user.account.application.service.command.SignUpLocalCommand
import org.example.user.account.application.service.command.SignUpOauth2Command
import org.example.user.account.application.service.command.UpdateProfileCommand
import org.example.user.account.domain.model.User

interface UserCommandUseCase {
    fun updateProfile(command: UpdateProfileCommand)
    fun signUpOauth2(command: SignUpOauth2Command): User
    fun signUpLocal(command: SignUpLocalCommand): User
}
