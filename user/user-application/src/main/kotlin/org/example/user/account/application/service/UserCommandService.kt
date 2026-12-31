package org.example.user.account.application.service

import org.example.common.time.Clock
import org.example.user.account.application.exception.UserNotFoundException
import org.example.user.account.application.port.`in`.UserCommandUseCase
import org.example.user.account.application.port.out.UserPersistencePort
import org.example.user.account.application.service.command.SignUpLocalCommand
import org.example.user.account.application.service.command.SignUpOauth2Command
import org.example.user.account.application.service.command.UpdateProfileCommand
import org.example.user.account.domain.model.User
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.temporal.ChronoUnit

@Service
class UserCommandService(
    private val userRepository: UserPersistencePort,
    private val passwordEncoder: PasswordEncoder,
    private val clock: Clock,
) : UserCommandUseCase {

    @Transactional
    override fun updateProfile(command: UpdateProfileCommand) {
        val publicId = command.publicId
        val user = userRepository.findByPublicId(publicId).orElseThrow { UserNotFoundException(publicId) }

        user.validateOwner(publicId)
        user.updateNickname(command.nickname)

        userRepository.updateProfile(user)
    }

    @Transactional
    override fun signUpOauth2(command: SignUpOauth2Command): User {
        val nickname = resolveAvailableOauth2Nickname(command.nickname)

        val newUser = User.ofOAuth2(command.sub, command.email, nickname)
        newUser.addRole(User.defaultRole, grantedAt())

        return userRepository.save(newUser)
    }

    @Transactional
    override fun signUpLocal(command: SignUpLocalCommand): User {
        val encodedPassword = passwordEncoder.encode(command.password)

        val newUser = User.ofLocal(command.email, command.nickname, encodedPassword)
        newUser.addRole(User.defaultRole, grantedAt())

        return userRepository.save(newUser)
    }

    /** DB 정밀도(밀리초)에 맞춰야 저장 직후의 값과 다시 읽은 값이 같다. */
    private fun grantedAt(): Instant = clock.now().truncatedTo(ChronoUnit.MILLIS)

    private fun resolveAvailableOauth2Nickname(nickname: String): String {
        if (!userRepository.existsByNickname(nickname)) return nickname

        var suffix = 1
        while (true) {
            val candidate = "$nickname$OAUTH2_NICKNAME_SUFFIX_SEPARATOR$suffix"
            if (!userRepository.existsByNickname(candidate)) return candidate

            suffix++
        }
    }

    private companion object {
        private const val OAUTH2_NICKNAME_SUFFIX_SEPARATOR = "_"
    }
}
